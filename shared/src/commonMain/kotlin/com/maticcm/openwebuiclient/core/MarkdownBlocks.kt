package com.maticcm.openwebuiclient.core

sealed interface MarkdownBlock {
    data class Text(val body: String, val level: Int = 0) : MarkdownBlock
    data class Item(val marker: String, val body: String, val checked: Boolean?) : MarkdownBlock
    data class Quote(val body: String) : MarkdownBlock
    data class Code(val language: String, val source: String, val fenceIndent: Int = 0) : MarkdownBlock {
        // Keep the original bytes for copy/save while rendering fenced code with
        // CommonMark's removal of up to the opening fence's indentation.
        val displaySource: String get() = if (fenceIndent == 0) source else source.lineSequence()
            .joinToString("\n") { line -> line.drop(line.takeWhile { it == ' ' }.length.coerceAtMost(fenceIndent)) }
    }
    data class Math(val latex: String, val closed: Boolean = true) : MarkdownBlock
    data class Mermaid(val source: String, val closed: Boolean = true) : MarkdownBlock
    data class Table(val rows: List<List<String>>, val alignments: List<ColumnAlignment>) : MarkdownBlock
    data object Rule : MarkdownBlock
}

private val headingLine = Regex("^(#{1,6})\\s+(.+)$")
private val itemLine = Regex("^\\s*([-*+]|\\d{1,8}[.)])\\s+(.+)$")
enum class ColumnAlignment { START, LEFT, CENTER, RIGHT }

private val taskPrefix = Regex("""^\[([ xX])]\s+""")
private val tableDivider = Regex("^:?-+:?$")
private val beginEquationLine = Regex("""^\\begin\{(equation\*?)\}(.*)$""")

private fun isRule(line: String): Boolean {
    val marker = line.firstOrNull() ?: return false
    return marker in "-*_" && line.count { it == marker } >= 3 &&
        line.all { it == marker || it == ' ' || it == '\t' }
}

private fun isEvenBackslashesBefore(text: String, index: Int): Boolean {
    var backslashes = 0
    var cursor = index - 1
    while (cursor >= 0 && text[cursor] == '\\') {
        backslashes++
        cursor--
    }
    return backslashes % 2 == 0
}

private fun findUnescapedDollarPair(text: String, start: Int): Int {
    var i = start
    while (i + 1 < text.length) {
        if (text[i] == '$' && text[i + 1] == '$' && isEvenBackslashesBefore(text, i)) {
            return i
        }
        i++
    }
    return -1
}

private fun findUnescapedClosingBracketMath(text: String, start: Int): Int {
    var i = start
    while (i + 1 < text.length) {
        if (text[i] == '\\' && text[i + 1] == ']' && isEvenBackslashesBefore(text, i)) {
            return i
        }
        i++
    }
    return -1
}

/**
 * Splits a Markdown table row into trimmed cells without breaking on `|` inside
 * inline code spans or inline math expressions (`$...$`, `\(...\)`).
 */
private fun tableCells(line: String): List<String> = buildList {
    val source = line.trim().removePrefix("|")
    val cell = StringBuilder()
    var i = 0
    var inCode = false
    var codeFenceTicks = 0
    var inDollarMath = false
    var inParenMath = false

    while (i < source.length) {
        val ch = source[i]
        when {
            inCode -> {
                if (ch == '`') {
                    var ticks = 0
                    while (i + ticks < source.length && source[i + ticks] == '`') ticks++
                    cell.append(source, i, i + ticks)
                    i += ticks
                    if (ticks == codeFenceTicks) {
                        inCode = false
                        codeFenceTicks = 0
                    }
                } else {
                    cell.append(ch)
                    i++
                }
            }
            inDollarMath -> {
                if (ch == '\\' && i + 1 < source.length) {
                    cell.append(ch).append(source[i + 1])
                    i += 2
                } else if (ch == '$') {
                    cell.append(ch)
                    inDollarMath = false
                    i++
                } else {
                    cell.append(ch)
                    i++
                }
            }
            inParenMath -> {
                if (ch == '\\' && source.getOrNull(i + 1) == ')' && isEvenBackslashesBefore(source, i)) {
                    cell.append("\\)")
                    inParenMath = false
                    i += 2
                } else {
                    cell.append(ch)
                    i++
                }
            }
            ch == '`' -> {
                var ticks = 0
                while (i + ticks < source.length && source[i + ticks] == '`') ticks++
                cell.append(source, i, i + ticks)
                inCode = true
                codeFenceTicks = ticks
                i += ticks
            }
            ch == '$' && source.getOrNull(i + 1) != '$' && isEvenBackslashesBefore(source, i) &&
                hasClosingSingleDollar(source, i + 1) -> {
                cell.append(ch)
                inDollarMath = true
                i++
            }
            ch == '\\' && source.getOrNull(i + 1) == '(' && isEvenBackslashesBefore(source, i) &&
                hasClosingParenMath(source, i + 2) -> {
                cell.append("\\(")
                inParenMath = true
                i += 2
            }
            ch == '|' -> {
                add(cell.toString().trim())
                cell.clear()
                i++
            }
            ch == '\\' && source.getOrNull(i + 1) == '|' -> {
                cell.append('|')
                i += 2
            }
            ch == '\\' && source.getOrNull(i + 1) == '\\' -> {
                cell.append("\\\\")
                i += 2
            }
            else -> {
                cell.append(ch)
                i++
            }
        }
    }
    if (cell.isNotEmpty()) add(cell.toString().trim())
}

private fun hasClosingSingleDollar(source: String, start: Int): Boolean {
    if (start >= source.length || source[start].isWhitespace()) return false
    var i = start
    while (i < source.length) {
        val ch = source[i]
        if (ch == '\\') {
            i += 2
        } else if (ch == '$' && source.getOrNull(i + 1) != '$') {
            return i > start && !source[i - 1].isWhitespace()
        } else {
            i++
        }
    }
    return false
}

private fun hasClosingParenMath(source: String, start: Int): Boolean {
    var i = start
    while (i + 1 < source.length) {
        if (source[i] == '\\' && source[i + 1] == ')' && isEvenBackslashesBefore(source, i)) {
            return true
        }
        i++
    }
    return false
}

private fun tableAlignment(header: String, divider: String?): List<ColumnAlignment>? {
    if (divider == null || '|' !in header || '|' !in divider) return null
    val markers = tableCells(divider)
    // Bound the rectangular Compose layout even for malformed, extremely wide model output.
    if (markers.size !in 1..64 || !markers.all(tableDivider::matches) || markers.size != tableCells(header).size) return null
    return markers.map {
        when {
            it.startsWith(':') && it.endsWith(':') -> ColumnAlignment.CENTER
            it.startsWith(':') -> ColumnAlignment.LEFT
            it.endsWith(':') -> ColumnAlignment.RIGHT
            else -> ColumnAlignment.START
        }
    }
}

private data class BlockMathResult(val block: MarkdownBlock.Math, val nextIndex: Int)

private fun tryParseBlockMath(lines: List<String>, startIndex: Int): BlockMathResult? {
    val trimmed = lines[startIndex].trim()

    if (trimmed.startsWith("$$")) {
        val closeOnFirst = findUnescapedDollarPair(trimmed, 2)
        if (closeOnFirst >= 0) {
            if (trimmed.substring(closeOnFirst + 2).isNotBlank()) return null
            val body = trimmed.substring(2, closeOnFirst).trim()
            if (body.isEmpty()) return null
            return BlockMathResult(MarkdownBlock.Math(body, closed = true), startIndex + 1)
        }
        val bodyLines = mutableListOf<String>()
        val firstRest = trimmed.drop(2)
        if (firstRest.isNotBlank()) bodyLines += firstRest
        var i = startIndex + 1
        var closed = false
        while (i < lines.size) {
            val current = lines[i]
            val currentTrimmed = current.trim()
            val closePos = findUnescapedDollarPair(currentTrimmed, 0)
            if (closePos >= 0 && currentTrimmed.substring(closePos + 2).isBlank()) {
                val beforeClose = currentTrimmed.substring(0, closePos)
                if (beforeClose.isNotBlank()) bodyLines += beforeClose
                closed = true
                i++
                break
            }
            bodyLines += current
            i++
        }
        return BlockMathResult(
            MarkdownBlock.Math(bodyLines.joinToString("\n").trim(), closed = closed),
            i,
        )
    }

    if (trimmed.startsWith("\\[")) {
        val closeOnFirst = findUnescapedClosingBracketMath(trimmed, 2)
        if (closeOnFirst >= 0) {
            if (trimmed.substring(closeOnFirst + 2).isNotBlank()) return null
            val body = trimmed.substring(2, closeOnFirst).trim()
            if (body.isEmpty()) return null
            return BlockMathResult(MarkdownBlock.Math(body, closed = true), startIndex + 1)
        }
        val bodyLines = mutableListOf<String>()
        val firstRest = trimmed.drop(2)
        if (firstRest.isNotBlank()) bodyLines += firstRest
        var i = startIndex + 1
        var closed = false
        while (i < lines.size) {
            val current = lines[i]
            val currentTrimmed = current.trim()
            val closePos = findUnescapedClosingBracketMath(currentTrimmed, 0)
            if (closePos >= 0 && currentTrimmed.substring(closePos + 2).isBlank()) {
                val beforeClose = currentTrimmed.substring(0, closePos)
                if (beforeClose.isNotBlank()) bodyLines += beforeClose
                closed = true
                i++
                break
            }
            bodyLines += current
            i++
        }
        return BlockMathResult(
            MarkdownBlock.Math(bodyLines.joinToString("\n").trim(), closed = closed),
            i,
        )
    }

    val eqMatch = beginEquationLine.matchEntire(trimmed)
    if (eqMatch != null) {
        val envName = eqMatch.groupValues[1]
        val endTag = "\\end{$envName}"
        val restOfFirst = eqMatch.groupValues[2]
        val closeOnFirst = restOfFirst.indexOf(endTag)
        if (closeOnFirst >= 0) {
            if (restOfFirst.substring(closeOnFirst + endTag.length).isNotBlank()) return null
            val body = restOfFirst.substring(0, closeOnFirst).trim()
            if (body.isEmpty()) return null
            return BlockMathResult(MarkdownBlock.Math(body, closed = true), startIndex + 1)
        }
        val bodyLines = mutableListOf<String>()
        if (restOfFirst.isNotBlank()) bodyLines += restOfFirst
        var i = startIndex + 1
        var closed = false
        while (i < lines.size) {
            val current = lines[i]
            val currentTrimmed = current.trim()
            val closePos = currentTrimmed.indexOf(endTag)
            if (closePos >= 0 && currentTrimmed.substring(closePos + endTag.length).isBlank()) {
                val beforeClose = currentTrimmed.substring(0, closePos)
                if (beforeClose.isNotBlank()) bodyLines += beforeClose
                closed = true
                i++
                break
            }
            bodyLines += current
            i++
        }
        return BlockMathResult(
            MarkdownBlock.Math(bodyLines.joinToString("\n").trim(), closed = closed),
            i,
        )
    }

    return null
}

private fun findTrailingBlockMathOpener(trimmed: String): Int {
    if (!trimmed.endsWith("$$") && !trimmed.endsWith("\\[")) return -1
    val openerIndex = trimmed.length - 2
    if (!isEvenBackslashesBefore(trimmed, openerIndex)) return -1
    // Ensure the trailing opener is not inside an inline code span or matched earlier.
    var inCode = false
    var ticks = 0
    var i = 0
    while (i < openerIndex) {
        if (trimmed[i] == '`') {
            var count = 0
            while (i + count < openerIndex && trimmed[i + count] == '`') count++
            if (!inCode) {
                inCode = true
                ticks = count
            } else if (count == ticks) {
                inCode = false
                ticks = 0
            }
            i += count
        } else if (trimmed[i] == '\\') {
            i += 2
        } else {
            i++
        }
    }
    if (inCode) return -1
    // If line ends with `$$`, ensure it isn't the closing of an earlier `$$` on the same line.
    if (trimmed.endsWith("$$")) {
        var count = 0
        var j = 0
        while (j + 1 < trimmed.length) {
            if (trimmed[j] == '\\') {
                j += 2
            } else if (trimmed[j] == '$' && trimmed[j + 1] == '$') {
                count++
                j += 2
            } else {
                j++
            }
        }
        if (count % 2 == 0) return -1
    }
    return openerIndex
}

private fun parseMultiLineBlockMathFromOpener(
    opener: String,
    lines: List<String>,
    startIndex: Int,
): BlockMathResult {
    val bodyLines = mutableListOf<String>()
    var i = startIndex + 1
    var closed = false
    while (i < lines.size) {
        val current = lines[i]
        val currentTrimmed = current.trim()
        val closePos = if (opener == "$$") {
            findUnescapedDollarPair(currentTrimmed, 0)
        } else {
            findUnescapedClosingBracketMath(currentTrimmed, 0)
        }
        if (closePos >= 0 && currentTrimmed.substring(closePos + 2).isBlank()) {
            val beforeClose = currentTrimmed.substring(0, closePos)
            if (beforeClose.isNotBlank()) bodyLines += beforeClose
            closed = true
            i++
            break
        }
        bodyLines += current
        i++
    }
    return BlockMathResult(
        MarkdownBlock.Math(bodyLines.joinToString("\n").trim(), closed = closed),
        i,
    )
}

private fun stripQuotePrefix(line: String): String {
    val afterMarker = line.trimStart().drop(1)
    return if (afterMarker.startsWith(' ')) afterMarker.drop(1) else afterMarker
}

private fun collectQuoteBlock(lines: List<String>, startIndex: Int): Pair<String, Int> {
    val first = stripQuotePrefix(lines[startIndex])
    val firstTrimmed = first.trim()
    val opensDollar = firstTrimmed.startsWith("$$") && findUnescapedDollarPair(firstTrimmed, 2) < 0
    val opensBracket = firstTrimmed.startsWith("\\[") && findUnescapedClosingBracketMath(firstTrimmed, 2) < 0
    if (!opensDollar && !opensBracket) {
        return first.trimStart() to (startIndex + 1)
    }

    val collected = mutableListOf(first)
    var i = startIndex + 1
    while (i < lines.size && lines[i].trimStart().startsWith(">")) {
        val qLine = stripQuotePrefix(lines[i])
        collected += qLine
        val qTrimmed = qLine.trim()
        val closes = if (opensDollar) {
            findUnescapedDollarPair(qTrimmed, 0) >= 0
        } else {
            findUnescapedClosingBracketMath(qTrimmed, 0) >= 0
        }
        i++
        if (closes) break
    }
    return collected.joinToString("\n").trim() to i
}

fun parseMarkdown(content: String): List<MarkdownBlock> = buildList {
    val lines = content.lineSequence().toList()
    // Keep source offsets separately from lineSequence, which removes line endings.
    // Code copying must preserve CRLF, lone CR and the final newline before a fence.
    val lineStarts = buildList {
        add(0)
        var offset = 0
        while (offset < content.length) {
            when (content[offset++]) {
                '\r' -> {
                    if (offset < content.length && content[offset] == '\n') offset++
                    add(offset)
                }
                '\n' -> add(offset)
            }
        }
    }
    var index = 0
    val paragraph = StringBuilder()
    var hardBreak = false
    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            add(MarkdownBlock.Text(paragraph.toString()))
            paragraph.clear()
        }
    }

    while (index < lines.size) {
        val line = lines[index]
        val trimmed = line.trim()
        val leadingSpaces = line.takeWhile { it == ' ' }.length
        val heading = headingLine.matchEntire(trimmed)
        val item = itemLine.matchEntire(line)
        val delimiter = if (leadingSpaces <= 3) trimmed.firstOrNull()?.takeIf { it == '`' || it == '~' } else null
        val fenceLength = if (delimiter == null) 0 else trimmed.takeWhile { it == delimiter }.length
        val alignment = tableAlignment(line, lines.getOrNull(index + 1))
        when {
            fenceLength >= 3 -> {
                flushParagraph()
                val code = mutableListOf<String>()
                val language = trimmed.drop(fenceLength).trim().takeWhile { !it.isWhitespace() }
                index++
                val codeStart = lineStarts.getOrElse(index) { content.length }
                var closed = false
                while (index < lines.size) {
                    val candidateLine = lines[index]
                    val candidateLead = candidateLine.takeWhile { it == ' ' }.length
                    val candidate = candidateLine.trim()
                    if (candidateLead <= 3 && candidate.length >= fenceLength && candidate.all { it == delimiter }) {
                        closed = true
                        break
                    }
                    code += candidateLine
                    index++
                }
                val source = code.joinToString("\n")
                if (language.equals("mermaid", ignoreCase = true)) {
                    add(MarkdownBlock.Mermaid(source, closed))
                } else {
                    val codeEnd = if (closed) lineStarts[index] else content.length
                    add(MarkdownBlock.Code(language, content.substring(codeStart, codeEnd), leadingSpaces))
                }
            }
            trimmed.isBlank() -> flushParagraph()
            else -> {
                val mathBlock = tryParseBlockMath(lines, index)
                when {
                    mathBlock != null -> {
                        flushParagraph()
                        add(mathBlock.block)
                        index = mathBlock.nextIndex
                        continue
                    }
                    heading != null -> {
                        flushParagraph()
                        add(MarkdownBlock.Text(heading.groupValues[2], heading.groupValues[1].length))
                    }
                    isRule(trimmed) -> {
                        flushParagraph()
                        add(MarkdownBlock.Rule)
                    }
                    item != null -> {
                        flushParagraph()
                        val marker = item.groupValues[1].takeIf { it.first().isDigit() } ?: "•"
                        val body = item.groupValues[2]
                        val task = taskPrefix.find(body)
                        add(MarkdownBlock.Item(marker, body.drop(task?.value?.length ?: 0), task?.let { it.groupValues[1] != " " }))
                    }
                    trimmed.startsWith(">") -> {
                        flushParagraph()
                        val (quoteBody, nextIdx) = collectQuoteBlock(lines, index)
                        add(MarkdownBlock.Quote(quoteBody))
                        index = nextIdx
                        continue
                    }
                    alignment != null -> {
                        flushParagraph()
                        val rows = mutableListOf(tableCells(line))
                        index += 2
                        while (index < lines.size && lines[index].contains('|')) rows += tableCells(lines[index++])
                        add(MarkdownBlock.Table(rows, alignment))
                        continue
                    }
                    else -> {
                        val trailingOpener = findTrailingBlockMathOpener(trimmed)
                        if (trailingOpener > 0) {
                            val prefix = trimmed.substring(0, trailingOpener).trimEnd()
                            if (prefix.isNotEmpty()) {
                                if (paragraph.isNotEmpty()) paragraph.append(if (hardBreak) '\n' else ' ')
                                paragraph.append(prefix)
                            }
                            flushParagraph()
                            val opener = trimmed.substring(trailingOpener)
                            val parsed = parseMultiLineBlockMathFromOpener(opener, lines, index)
                            add(parsed.block)
                            index = parsed.nextIndex
                            continue
                        }
                        if (paragraph.isNotEmpty()) paragraph.append(if (hardBreak) '\n' else ' ')
                        val slashBreak = line.takeLastWhile { it == '\\' }.length % 2 == 1 &&
                            !lines.getOrNull(index + 1).isNullOrBlank()
                        paragraph.append(if (slashBreak) trimmed.dropLast(1) else trimmed)
                        hardBreak = slashBreak || line.endsWith("  ")
                    }
                }
            }
        }
        index++
    }
    flushParagraph()
}
