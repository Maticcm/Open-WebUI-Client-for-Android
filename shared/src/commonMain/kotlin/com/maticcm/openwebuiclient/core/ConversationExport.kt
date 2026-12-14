package com.maticcm.openwebuiclient.core

enum class ChatExportFormat(val extension: String, val mediaType: String) {
    MARKDOWN("md", "text/markdown"),
    TEXT("txt", "text/plain"),
}

private val forbiddenName = Regex("""[\\/:*?"<>|\u0000-\u001f\u007f-\u009f\u202a-\u202e\u2066-\u2069]""")
private val detailTag = Regex("""<(/?)(details|think)(?:\s[^<>]*)?>""", RegexOption.IGNORE_CASE)

/** Match the upstream transcript export. Never include a separate reasoning field or tool details. */
private fun String.visibleTranscript(): String {
    val first = detailTag.find(this) ?: return this
    return buildString {
        var cursor = 0
        val nested = mutableListOf<String>()
        var tag: MatchResult? = first
        while (tag != null) {
            if (nested.isEmpty()) append(this@visibleTranscript, cursor, tag.range.first)
            val name = tag.groupValues[2].lowercase()
            if (tag.groupValues[1].isEmpty()) nested += name
            else if (nested.lastOrNull() == name) nested.removeAt(nested.lastIndex)
            cursor = tag.range.last + 1
            tag = tag.next()
        }
        // A truncated details block must not disclose its unfinished contents.
        if (nested.isEmpty()) append(this@visibleTranscript, cursor, this@visibleTranscript.length)
    }.trim('\n', '\r')
}

fun Conversation.exportName(format: ChatExportFormat): String {
    // Keep room for the extension even on filesystems with a 255-byte limit.
    val stem = title.take(72).trimEnd { it.isHighSurrogate() }
        .replace(forbiddenName, " ").replace(Regex("""\s+"""), " ").trim(' ', '.').ifBlank { "conversation" }
    return "chat-$stem.${format.extension}"
}

/** Only the currently visible branch. Stream to the destination without assembling another entire chat. */
fun Conversation.writeTranscript(destination: Appendable, format: ChatExportFormat) {
    val markdown = format == ChatExportFormat.MARKDOWN
    if (markdown) {
        val heading = title.replace(Regex("""\s+"""), " ").trim().ifBlank { "Conversation" }
        destination.append("# ")
        for (char in heading) {
            if (char in "\\`*_{}[]<>()#+-.!|~") destination.append('\\')
            destination.append(char)
        }
        destination.append("\n\n")
    }
    messages.forEachIndexed { index, message ->
        if (index != 0) destination.append("\n\n")
        if (markdown) {
            destination.append(if (message.role == Role.USER) "## User" else "## Assistant").append("\n\n")
        } else {
            destination.append("### ").append(message.role.name).append('\n')
        }
        val content = message.text.visibleTranscript()
        destination.append(if (markdown) content else content.trim())
    }
}
