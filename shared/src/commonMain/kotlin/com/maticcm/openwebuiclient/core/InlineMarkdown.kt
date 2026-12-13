package com.maticcm.openwebuiclient.core

sealed interface InlineSegment {
    data class Text(
        val text: String,
        val bold: Boolean = false,
        val italic: Boolean = false,
        val strikethrough: Boolean = false,
        val code: Boolean = false,
        val linkUrl: String? = null,
    ) : InlineSegment

    data class Math(
        val latex: String,
        val displayMode: Boolean = false,
    ) : InlineSegment
}

private data class SpanStyleFlags(
    val bold: Boolean = false,
    val italic: Boolean = false,
    val strikethrough: Boolean = false,
    val linkUrl: String? = null,
)

private val cjkRanges = arrayOf(
    0x3000..0x303F, // CJK Symbols and Punctuation
    0x3040..0x309F, // Hiragana
    0x30A0..0x30FF, // Katakana
    0x3400..0x4DBF, // CJK Extension A
    0x4E00..0x9FFF, // CJK Unified Ideographs
    0xAC00..0xD7AF, // Hangul Syllables
    0xF900..0xFAFF, // CJK Compatibility Ideographs
    0xFF00..0xFFEF, // Halfwidth and Fullwidth Forms
)

private const val EXTRA_SURROUNDING_CHARS =
    ".,;:?!~'\"()[]{}<>@#$%^&*-_=+/\\|`。，、､;；„“‘’“”（）「」『』［］《》【】‹›«»…⋯‐‑–—:：？！～⇒"

private const val ASCII_PUNCTUATION = "!\"#$%&'()*+,-./:;<=>?@[\\]^_`{|}~"

/**
 * Matches Open WebUI's `ALLOWED_SURROUNDING_CHARS` boundary check so math delimiters
 * recognize punctuation, whitespace, and CJK scripts without falsely matching currency.
 */
internal fun isAllowedMathSurroundingChar(ch: Char?): Boolean {
    if (ch == null) return true
    if (ch.isWhitespace()) return true
    if (ch in EXTRA_SURROUNDING_CHARS) return true
    val code = ch.code
    return cjkRanges.any { code in it }
}

private fun isEvenBackslashesBefore(text: String, index: Int): Boolean {
    var count = 0
    var cursor = index - 1
    while (cursor >= 0 && text[cursor] == '\\') {
        count++
        cursor--
    }
    return count % 2 == 0
}

private fun findClosingDoubleDollar(text: String, start: Int): Int {
    var i = start
    while (i + 1 < text.length) {
        if (text[i] == '\\') {
            i += 2
        } else if (text[i] == '$' && text[i + 1] == '$') {
            return i
        } else {
            i++
        }
    }
    return -1
}

private fun findClosingSingleDollar(text: String, start: Int): Int {
    if (start >= text.length || text[start].isWhitespace()) return -1
    var i = start
    while (i < text.length) {
        val ch = text[i]
        when {
            ch == '\n' -> return -1
            ch == '\\' -> i += 2
            ch == '$' -> {
                if (text.getOrNull(i + 1) == '$') return -1
                if (i == start || text[i - 1].isWhitespace()) return -1
                val after = text.getOrNull(i + 1)
                if (after == '$') return -1
                if (!isAllowedMathSurroundingChar(after)) return -1
                return i
            }
            else -> i++
        }
    }
    return -1
}

private fun findClosingEscapedDelimiter(text: String, start: Int, closingChar: Char): Int {
    var i = start
    while (i + 1 < text.length) {
        if (text[i] == '\\' && text[i + 1] == closingChar && isEvenBackslashesBefore(text, i)) {
            return i
        }
        i++
    }
    return -1
}

private fun findClosingBrace(text: String, openBraceIndex: Int): Int {
    var depth = 0
    var i = openBraceIndex
    while (i < text.length) {
        val ch = text[i]
        when {
            ch == '\\' -> i += 2
            ch == '{' -> {
                depth++
                i++
            }
            ch == '}' -> {
                depth--
                if (depth == 0) return i
                i++
            }
            else -> i++
        }
    }
    return -1
}

private fun findClosingCodeSpan(text: String, start: Int, tickCount: Int): Int {
    var i = start
    while (i < text.length) {
        val ch = text[i]
        if (ch == '\n' && tickCount == 1) return -1
        if (ch == '`') {
            var count = 0
            while (i + count < text.length && text[i + count] == '`') count++
            if (count == tickCount) return i
            i += count
        } else {
            i++
        }
    }
    return -1
}

private fun stripSingleCodeSpanPadding(raw: String): String {
    if (raw.length >= 2 && raw.first() == ' ' && raw.last() == ' ' && raw.any { it != ' ' }) {
        return raw.substring(1, raw.length - 1)
    }
    return raw
}

private val urlPattern = Regex("""^https?://[^\s<>]+$""")

private fun tryMatchLink(text: String, start: Int): Triple<String, String, Int>? {
    if (text[start] != '[') return null
    var depth = 0
    var i = start + 1
    var closeBracket = -1
    while (i < text.length) {
        val ch = text[i]
        when {
            ch == '\n' -> return null
            ch == '\\' -> i += 2
            ch == '[' -> {
                depth++
                i++
            }
            ch == ']' -> {
                if (depth == 0) {
                    closeBracket = i
                    break
                }
                depth--
                i++
            }
            else -> i++
        }
    }
    if (closeBracket <= start + 1 || text.getOrNull(closeBracket + 1) != '(') return null

    var parenDepth = 0
    var j = closeBracket + 2
    var closeParen = -1
    while (j < text.length) {
        val ch = text[j]
        when {
            ch == '\n' || ch.isWhitespace() -> return null
            ch == '\\' -> j += 2
            ch == '(' -> {
                parenDepth++
                j++
            }
            ch == ')' -> {
                if (parenDepth == 0) {
                    closeParen = j
                    break
                }
                parenDepth--
                j++
            }
            else -> j++
        }
    }
    if (closeParen < 0) return null
    val url = text.substring(closeBracket + 2, closeParen)
    if (!urlPattern.matches(url)) return null
    val label = text.substring(start + 1, closeBracket)
    return Triple(label, url, closeParen + 1)
}

private fun tryMatchAngleAutolink(text: String, start: Int): Pair<String, Int>? {
    if (text[start] != '<') return null
    val close = text.indexOf('>', start + 1)
    if (close <= start + 1) return null
    val inside = text.substring(start + 1, close)
    if (inside.any { it.isWhitespace() || it == '<' }) return null
    if (!urlPattern.matches(inside)) return null
    return inside to (close + 1)
}

private fun isAllowedAutolinkPrefix(prev: Char?): Boolean =
    prev == null || prev.isWhitespace() || prev in "([{\"'«「（"

private fun tryMatchBareAutolink(text: String, start: Int): Triple<String, String, Int>? {
    if (!isAllowedAutolinkPrefix(text.getOrNull(start - 1))) return null
    val isHttps = text.startsWith("https://", start, ignoreCase = true)
    val isHttp = !isHttps && text.startsWith("http://", start, ignoreCase = true)
    val isWww = !isHttps && !isHttp && text.startsWith("www.", start, ignoreCase = true)
    if (!isHttps && !isHttp && !isWww) return null

    var end = start
    while (end < text.length) {
        val ch = text[end]
        if (ch.isWhitespace() || ch in "<>\"'`") break
        end++
    }
    var raw = text.substring(start, end)
    while (raw.isNotEmpty()) {
        val last = raw.last()
        when {
            last in ".,;:!?*_~'\"" -> raw = raw.dropLast(1)
            last == ')' && raw.count { it == ')' } > raw.count { it == '(' } -> raw = raw.dropLast(1)
            last == ']' && raw.count { it == ']' } > raw.count { it == '[' } -> raw = raw.dropLast(1)
            last == '}' && raw.count { it == '}' } > raw.count { it == '{' } -> raw = raw.dropLast(1)
            else -> break
        }
    }

    val hostStart = when {
        isHttps -> 8
        isHttp -> 7
        else -> 4
    }
    if (raw.length <= hostStart) return null
    val host = raw.substring(hostStart).substringBefore('/').substringBefore('?').substringBefore('#')
    if (host.isEmpty() || '.' !in host && !host.startsWith("localhost", ignoreCase = true) && !host.all { it.isDigit() || it == '.' }) {
        return null
    }
    if (isWww && host.substringAfterLast('.').length < 2) return null

    val url = if (isWww) "https://$raw" else raw
    return Triple(raw, url, start + raw.length)
}

private fun findClosingDelimiterOutsideMathAndCode(
    text: String,
    start: Int,
    delimiter: String,
    requireWordBoundaryForUnderscore: Boolean = false,
): Int {
    var i = start
    while (i + delimiter.length <= text.length) {
        val ch = text[i]
        if (ch == '\n') return -1
        if (ch == '\\') {
            val next = text.getOrNull(i + 1)
            if (next == '(') {
                val close = findClosingEscapedDelimiter(text, i + 2, ')')
                if (close >= 0) {
                    i = close + 2
                    continue
                }
            } else if (next == '[') {
                val close = findClosingEscapedDelimiter(text, i + 2, ']')
                if (close >= 0) {
                    i = close + 2
                    continue
                }
            }
            i += 2
            continue
        }
        if (ch == '`') {
            var ticks = 0
            while (i + ticks < text.length && text[i + ticks] == '`') ticks++
            val close = findClosingCodeSpan(text, i + ticks, ticks)
            if (close >= 0) {
                i = close + ticks
                continue
            }
        }
        if (ch == '$' && text.getOrNull(i + 1) == '$') {
            val close = findClosingDoubleDollar(text, i + 2)
            if (close >= 0) {
                i = close + 2
                continue
            }
        } else if (ch == '$' && isAllowedMathSurroundingChar(text.getOrNull(i - 1))) {
            val close = findClosingSingleDollar(text, i + 1)
            if (close >= 0) {
                i = close + 1
                continue
            }
        }
        if (text.startsWith(delimiter, i)) {
            if (i > start) {
                if (requireWordBoundaryForUnderscore) {
                    val before = text[i - 1]
                    val after = text.getOrNull(i + delimiter.length)
                    val touchesWordInside = !before.isWhitespace()
                    val stuckInsideWord = after != null && after.isLetterOrDigit() && before.isLetterOrDigit()
                    if (touchesWordInside && !stuckInsideWord) return i
                } else {
                    return i
                }
            }
        }
        i++
    }
    return -1
}

fun parseInlineSegments(text: String, streaming: Boolean = false): List<InlineSegment> {
    if (text.isEmpty()) return emptyList()
    val raw = mutableListOf<InlineSegment>()
    parseInto(text, SpanStyleFlags(), streaming, raw)
    return mergeAdjacentText(raw)
}

private fun parseInto(
    text: String,
    style: SpanStyleFlags,
    streaming: Boolean,
    out: MutableList<InlineSegment>,
) {
    var i = 0
    val plain = StringBuilder()

    fun flushPlain() {
        if (plain.isNotEmpty()) {
            out += InlineSegment.Text(
                text = plain.toString(),
                bold = style.bold,
                italic = style.italic,
                strikethrough = style.strikethrough,
                linkUrl = style.linkUrl,
            )
            plain.clear()
        }
    }

    while (i < text.length) {
        val ch = text[i]

        // 1. Inline code spans have highest precedence and preserve literal LaTeX and backslashes.
        if (ch == '`') {
            var ticks = 0
            while (i + ticks < text.length && text[i + ticks] == '`') ticks++
            val close = findClosingCodeSpan(text, i + ticks, ticks)
            if (close >= 0) {
                val body = stripSingleCodeSpanPadding(text.substring(i + ticks, close))
                if (body.isNotEmpty()) {
                    flushPlain()
                    out += InlineSegment.Text(
                        text = body,
                        bold = style.bold,
                        italic = style.italic,
                        strikethrough = style.strikethrough,
                        code = true,
                        linkUrl = style.linkUrl,
                    )
                    i = close + ticks
                    continue
                }
            }
            plain.append(text, i, i + ticks)
            i += ticks
            continue
        }

        // 2. Backslash-based math delimiters: \(...\), \[...\], \ce{...}, \pu{...},
        //    followed by CommonMark ASCII punctuation backslash escapes.
        if (ch == '\\' && i + 1 < text.length) {
            val next = text[i + 1]
            if (next == '(') {
                val close = findClosingEscapedDelimiter(text, i + 2, ')')
                if (close >= 0) {
                    val body = text.substring(i + 2, close).trim()
                    if (body.isNotEmpty()) {
                        flushPlain()
                        out += InlineSegment.Math(body, displayMode = false)
                        i = close + 2
                        continue
                    }
                }
                if (streaming) {
                    plain.append("\\(")
                    i += 2
                    continue
                }
            } else if (next == '[') {
                val close = findClosingEscapedDelimiter(text, i + 2, ']')
                if (close >= 0) {
                    val body = text.substring(i + 2, close).trim()
                    if (body.isNotEmpty()) {
                        flushPlain()
                        out += InlineSegment.Math(body, displayMode = true)
                        i = close + 2
                        continue
                    }
                }
                if (streaming) {
                    plain.append("\\[")
                    i += 2
                    continue
                }
            } else if ((text.startsWith("\\ce{", i) || text.startsWith("\\pu{", i)) &&
                isAllowedMathSurroundingChar(text.getOrNull(i - 1))
            ) {
                val closeBrace = findClosingBrace(text, i + 3)
                if (closeBrace >= 0) {
                    val after = text.getOrNull(closeBrace + 1)
                    val inner = text.substring(i + 4, closeBrace).trim()
                    if (inner.isNotEmpty() && isAllowedMathSurroundingChar(after)) {
                        flushPlain()
                        out += InlineSegment.Math(text.substring(i, closeBrace + 1), displayMode = false)
                        i = closeBrace + 1
                        continue
                    }
                }
            }

            if (next in ASCII_PUNCTUATION) {
                plain.append(next)
                i += 2
                continue
            }
        }

        // 3. Dollar-based math delimiters: $$...$$ and $...$.
        if (ch == '$') {
            val prev = text.getOrNull(i - 1)
            if (text.getOrNull(i + 1) == '$') {
                if (isAllowedMathSurroundingChar(prev)) {
                    val close = findClosingDoubleDollar(text, i + 2)
                    if (close >= 0) {
                        val after = text.getOrNull(close + 2)
                        val body = text.substring(i + 2, close).trim()
                        if (body.isNotEmpty() && isAllowedMathSurroundingChar(after)) {
                            flushPlain()
                            out += InlineSegment.Math(body, displayMode = true)
                            i = close + 2
                            continue
                        }
                    }
                }
                plain.append("$$")
                i += 2
                continue
            } else if (isAllowedMathSurroundingChar(prev)) {
                val close = findClosingSingleDollar(text, i + 1)
                if (close >= 0) {
                    val body = text.substring(i + 1, close).trim()
                    if (body.isNotEmpty()) {
                        flushPlain()
                        out += InlineSegment.Math(body, displayMode = false)
                        i = close + 1
                        continue
                    }
                }
            }
        }

        // 4. Markdown links [label](https://...) and angle-bracket autolinks <https://...>.
        if (ch == '[') {
            val link = tryMatchLink(text, i)
            if (link != null) {
                flushPlain()
                parseInto(link.first, style.copy(linkUrl = link.second), streaming, out)
                i = link.third
                continue
            }
        }

        if (ch == '<' && style.linkUrl == null) {
            val angleLink = tryMatchAngleAutolink(text, i)
            if (angleLink != null) {
                flushPlain()
                out += InlineSegment.Text(
                    text = angleLink.first,
                    bold = style.bold,
                    italic = style.italic,
                    strikethrough = style.strikethrough,
                    linkUrl = angleLink.first,
                )
                i = angleLink.second
                continue
            }
        }

        // 5. Bare plain-text URL autolinks (https://, http://, www.).
        if ((ch == 'h' || ch == 'H' || ch == 'w' || ch == 'W') && style.linkUrl == null) {
            val bare = tryMatchBareAutolink(text, i)
            if (bare != null) {
                flushPlain()
                out += InlineSegment.Text(
                    text = bare.first,
                    bold = style.bold,
                    italic = style.italic,
                    strikethrough = style.strikethrough,
                    linkUrl = bare.second,
                )
                i = bare.third
                continue
            }
        }

        // 6. Bold **...** and __...__.
        if (text.startsWith("**", i)) {
            val close = findClosingDelimiterOutsideMathAndCode(text, i + 2, "**")
            if (close > i + 2) {
                flushPlain()
                parseInto(text.substring(i + 2, close), style.copy(bold = true), streaming, out)
                i = close + 2
                continue
            }
        }
        if (text.startsWith("__", i) && text.getOrNull(i - 1)?.isLetterOrDigit() != true) {
            val close = findClosingDelimiterOutsideMathAndCode(text, i + 2, "__", requireWordBoundaryForUnderscore = true)
            if (close > i + 2) {
                flushPlain()
                parseInto(text.substring(i + 2, close), style.copy(bold = true), streaming, out)
                i = close + 2
                continue
            }
        }

        // 7. Strikethrough ~~...~~.
        if (text.startsWith("~~", i)) {
            val close = findClosingDelimiterOutsideMathAndCode(text, i + 2, "~~")
            if (close > i + 2) {
                flushPlain()
                parseInto(text.substring(i + 2, close), style.copy(strikethrough = true), streaming, out)
                i = close + 2
                continue
            }
        }

        // 8. Italic *...* and _..._.
        if (ch == '*' && text.getOrNull(i + 1) != '*') {
            val close = findClosingDelimiterOutsideMathAndCode(text, i + 1, "*")
            if (close > i + 1) {
                flushPlain()
                parseInto(text.substring(i + 1, close), style.copy(italic = true), streaming, out)
                i = close + 1
                continue
            }
        }
        if (ch == '_' && text.getOrNull(i + 1) != '_' &&
            text.getOrNull(i - 1)?.isLetterOrDigit() != true &&
            text.getOrNull(i + 1)?.isWhitespace() != true
        ) {
            val close = findClosingDelimiterOutsideMathAndCode(text, i + 1, "_", requireWordBoundaryForUnderscore = true)
            if (close > i + 1) {
                flushPlain()
                parseInto(text.substring(i + 1, close), style.copy(italic = true), streaming, out)
                i = close + 1
                continue
            }
        }

        plain.append(ch)
        i++
    }
    flushPlain()
}

private fun mergeAdjacentText(segments: List<InlineSegment>): List<InlineSegment> {
    if (segments.size <= 1) return segments
    return buildList(segments.size) {
        for (segment in segments) {
            val last = lastOrNull()
            if (segment is InlineSegment.Text && last is InlineSegment.Text &&
                last.bold == segment.bold &&
                last.italic == segment.italic &&
                last.strikethrough == segment.strikethrough &&
                last.code == segment.code &&
                last.linkUrl == segment.linkUrl
            ) {
                set(lastIndex, last.copy(text = last.text + segment.text))
            } else {
                add(segment)
            }
        }
    }
}
