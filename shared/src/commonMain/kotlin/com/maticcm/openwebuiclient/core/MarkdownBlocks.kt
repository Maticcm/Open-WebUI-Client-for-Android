package com.maticcm.openwebuiclient.core

sealed interface MarkdownBlock {
    data class Text(val body: String, val level: Int = 0) : MarkdownBlock
    data class Item(val marker: String, val body: String, val checked: Boolean?) : MarkdownBlock
    data class Quote(val body: String) : MarkdownBlock
    data class Code(val language: String, val source: String) : MarkdownBlock
    data class Table(val rows: List<List<String>>, val alignments: List<ColumnAlignment>) : MarkdownBlock
    data object Rule : MarkdownBlock
}

private val headingLine = Regex("^(#{1,6})\\s+(.+)$")
private val itemLine = Regex("^\\s*([-*+]|\\d{1,8}[.)])\\s+(.+)$")
enum class ColumnAlignment { START, LEFT, CENTER, RIGHT }

private val taskPrefix = Regex("""^\[([ xX])]\s+""")
private val tableDivider = Regex("^:?-+:?$")

private fun isRule(line: String): Boolean {
    val marker = line.firstOrNull() ?: return false
    return marker in "-*_" && line.count { it == marker } >= 3 &&
        line.all { it == marker || it == ' ' || it == '\t' }
}

private fun tableCells(line: String): List<String> = buildList {
    val source = line.trim().removePrefix("|")
    val cell = StringBuilder()
    var i = 0
    while (i < source.length) {
        val ch = source[i++]
        when {
            ch == '|' -> {
                add(cell.toString().trim())
                cell.clear()
            }
            ch == '\\' && source.getOrNull(i) == '|' -> cell.append(source[i++])
            ch == '\\' && source.getOrNull(i) == '\\' -> cell.append(ch).append(source[i++])
            else -> cell.append(ch)
        }
    }
    if (cell.isNotEmpty()) add(cell.toString().trim())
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

fun parseMarkdown(content: String): List<MarkdownBlock> = buildList {
    val lines = content.lineSequence().toList()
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
        val heading = headingLine.matchEntire(trimmed)
        val item = itemLine.matchEntire(line)
        val delimiter = trimmed.firstOrNull()?.takeIf { it == '`' || it == '~' }
        val fenceLength = if (delimiter == null) 0 else trimmed.takeWhile { it == delimiter }.length
        val alignment = tableAlignment(line, lines.getOrNull(index + 1))
        when {
            fenceLength >= 3 -> {
                flushParagraph()
                val code = mutableListOf<String>()
                val language = trimmed.drop(fenceLength).trim().takeWhile { !it.isWhitespace() }
                index++
                while (index < lines.size) {
                    val candidate = lines[index].trim()
                    if (candidate.length >= fenceLength && candidate.all { it == delimiter }) break
                    code += lines[index++]
                }
                add(MarkdownBlock.Code(language, code.joinToString("\n")))
            }
            trimmed.isBlank() -> flushParagraph()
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
                add(MarkdownBlock.Quote(trimmed.drop(1).trimStart()))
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
                if (paragraph.isNotEmpty()) paragraph.append(if (hardBreak) '\n' else ' ')
                val slashBreak = line.takeLastWhile { it == '\\' }.length % 2 == 1 &&
                    !lines.getOrNull(index + 1).isNullOrBlank()
                paragraph.append(if (slashBreak) trimmed.dropLast(1) else trimmed)
                hardBreak = slashBreak || line.endsWith("  ")
            }
        }
        index++
    }
    flushParagraph()
}
