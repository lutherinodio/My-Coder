package ai.antigem.data.agent

import ai.antigem.domain.model.ChatAttachment

/** Pure text helpers shared by PromptExpansion, AttachedFiles and portable agent backends. */
internal object PromptText {
    /** The hidden `<mycoder-expansion command="…">` blocks; `antigem-expansion` is the old name, still in old chats. */
    internal const val TAG = "mycoder-expansion"
    private const val OLD_TAG = "antigem-expansion"
    private val TAG_NAME = "(?:$TAG|$OLD_TAG)"
    internal val BLOCK = Regex("<$TAG_NAME command=\"([^\"]*)\">[\\s\\S]*?</$TAG_NAME>")
    private val ATTACHED_FILES = Regex("<attached-files>[\\s\\S]*?</attached-files>")

    /** Hidden marker emitted by an assistant to lock/end an unproductive or hostile conversation. */
    const val END_CONVERSATION_MARKER = "<!-- end_conversation -->"
    private val REACT_EMOJI = Regex("""<!--\s*react_emoji:\s*([^\r\n>]+?)\s*-->""")
    private val REACT_GIF = Regex("""<!--\s*react_gif:\s*(https://[^\s>]+)\s*-->""")

    /** Extracts (emojis, gifUrls) from hidden reaction markers in an assistant message. */
    fun extractReactions(raw: String): Pair<List<String>, List<String>> {
        if ("react_" !in raw) return emptyList<String>() to emptyList()
        val emojis = REACT_EMOJI.findAll(raw).map { it.groupValues[1].trim() }.filter { it.isNotEmpty() }.distinct().toList()
        val gifs = REACT_GIF.findAll(raw).map { it.groupValues[1].trim() }.filter { it.startsWith("https://") }.distinct().toList()
        return emojis to gifs
    }

    /** A closer inside a variable value would end the block early; the word joiner keeps the text but breaks the tag. */
    internal fun breakClosers(value: String): String =
        value.replace("</$TAG>", "</$TAG\u2060>").replace("</$OLD_TAG>", "</$OLD_TAG\u2060>")

    fun collapse(text: String): String {
        var out = if (!text.contains("<$TAG ") && !text.contains("<$OLD_TAG ")) text
        else BLOCK.replace(text) { unescape(it.groupValues[1]) }
        if (END_CONVERSATION_MARKER in out) out = out.replace(END_CONVERSATION_MARKER, "")
        if ("react_" in out) {
            out = REACT_EMOJI.replace(out, "")
            out = REACT_GIF.replace(out, "")
        }
        return if (out === text) text else out.trimEnd()
    }

    fun cleanTitle(title: String): String {
        if (!title.contains("<$TAG") && !title.contains("<$OLD_TAG") && !title.contains("<attached-files>")) return title
        return collapse(title)
            .replace(ATTACHED_FILES, "")
            .substringBefore("<$TAG")
            .substringBefore("<$OLD_TAG")
            .substringBefore("<attached-files>")
            .trim()
    }

    fun escape(value: String): String =
        value.replace("&", "&amp;").replace("\"", "&quot;").replace("<", "&lt;").replace(">", "&gt;")

    fun unescape(value: String): String =
        value.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&amp;", "&")
}

/** Portable parser for hidden `<attached-files>` blocks in user prompts. */
internal object AttachedFileBlocks {
    private const val OCTET = "application/octet-stream"
    private const val ORIGINAL_NOTE = "full-size original of an image attached above"

    class Ref(val path: String, val mimeType: String, val size: Long, val originalOfImage: Boolean = false)

    private val BLOCK = Regex("""\s*<attached-files>\n([\s\S]*?)\n?</attached-files>\s*""")
    private val LINE = Regex("""^- (?:`(.+)`|(/.+)) \(([^,()]+), (\d+) bytes(?:, ([^()]*))?\)$""")

    fun parse(text: String): List<Ref> {
        if (!text.contains("<attached-files>")) return emptyList()
        return BLOCK.findAll(text).flatMap { it.groupValues[1].lines() }.mapNotNull { line ->
            LINE.find(line.trim())?.let { m ->
                val path = m.groupValues[1].ifBlank { m.groupValues[2] }
                Ref(path, m.groupValues[3].trim(), m.groupValues[4].toLongOrNull() ?: 0, m.groupValues[5].contains(ORIGINAL_NOTE))
            }
        }.toList()
    }

    fun extract(text: String, idPrefix: String, rawUrl: (String) -> String): Pair<String, List<ChatAttachment>> {
        if (!text.contains("<attached-files>")) return text to emptyList()
        val cards = parse(text).filter { !it.originalOfImage }.mapIndexed { i, r ->
            ChatAttachment(
                id = "${idPrefix}_file_$i",
                name = r.path.trimEnd('/').substringAfterLast('/'),
                path = r.path,
                isImage = false,
                size = r.size,
                mimeType = r.mimeType,
                url = rawUrl(r.path),
                reference = true
            )
        }
        return BLOCK.replace(text, "\n\n").trim() to cards
    }

    fun fallbackMimeOf(name: String): String = when (name.substringAfterLast('/').substringAfterLast('.', "").lowercase()) {
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "gif" -> "image/gif"
        "svg" -> "image/svg+xml"
        "pdf" -> "application/pdf"
        "json" -> "application/json"
        "txt", "log" -> "text/plain"
        "md" -> "text/markdown"
        "html", "htm" -> "text/html"
        "csv" -> "text/csv"
        "mp3" -> "audio/mpeg"
        "m4a" -> "audio/mp4"
        "wav" -> "audio/wav"
        "ogg" -> "audio/ogg"
        "mp4" -> "video/mp4"
        "webm" -> "video/webm"
        else -> OCTET
    }
}
