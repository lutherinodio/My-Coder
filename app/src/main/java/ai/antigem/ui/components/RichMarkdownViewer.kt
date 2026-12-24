package ai.antigem.ui.components

import android.annotation.SuppressLint
import android.graphics.Color
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Renders Markdown in a WebView with GitHub-style CSS so links, images, GIFs, tables, code,
 * raw HTML and CSS animations work like on GitHub. Used by the .MD preview's "Rich" mode.
 *
 * The converter is a pragmatic CommonMark subset (not a full spec implementation): headings,
 * emphasis, code, links, images, lists, tables, blockquotes, rules, paragraphs and raw HTML
 * blocks are passed through so authors can embed `<style>`, `<img>`, `<video>`, etc.
 */
object RichMarkdown {

    fun escapeHtml(text: String): String = text
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;")

    /** Inline Markdown: code, bold, italic, links, images. Input is already HTML-escaped. */
    private fun inline(text: String): String {
        var out = text
        // inline code first so its contents are not further processed
        out = Regex("`([^`]+)`").replace(out) { "<code>${it.groupValues[1]}</code>" }
        // images ![alt](src)
        out = Regex("!\\[([^\\]]*)]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)").replace(out) { m ->
            "<img src=\"${m.groupValues[2]}\" alt=\"${m.groupValues[1]}\" loading=\"lazy\">"
        }
        // links [text](href)
        out = Regex("\\[([^\\]]+)]\\(([^)\\s]+)(?:\\s+\"[^\"]*\")?\\)").replace(out) { m ->
            "<a href=\"${m.groupValues[2]}\">${m.groupValues[1]}</a>"
        }
        // bold then italic
        out = Regex("\\*\\*([^*]+)\\*\\*").replace(out, "<strong>$1</strong>")
        out = Regex("__([^_]+)__").replace(out, "<strong>$1</strong>")
        out = Regex("(?<![a-zA-Z0-9])\\*([^*]+)\\*(?![a-zA-Z0-9])").replace(out, "<em>$1</em>")
        out = Regex("(?<![a-zA-Z0-9])_([^_]+)_(?![a-zA-Z0-9])").replace(out, "<em>$1</em>")
        // strikethrough
        out = Regex("~~([^~]+)~~").replace(out, "<del>$1</del>")
        return out
    }

    private fun isRawHtmlBlock(line: String): Boolean =
        line.trimStart().startsWith("<") && (line.contains(">") )

    /** Convert Markdown to an HTML body fragment (no <html>/<head> wrapper). */
    fun toHtml(markdown: String): String {
        val lines = markdown.replace("\r\n", "\n").split("\n")
        val sb = StringBuilder()
        var i = 0
        var inCode = false
        val code = StringBuilder()
        var codeLang = ""
        var listType: Char? = null // 'u' or 'o'
        var inTable = false

        fun closeList() {
            if (listType == 'u') sb.append("</ul>\n") else if (listType == 'o') sb.append("</ol>\n")
            listType = null
        }
        fun closeTable() { if (inTable) { sb.append("</tbody></table>\n"); inTable = false } }

        fun flushParagraph(buf: StringBuilder) {
            if (buf.isNotEmpty()) {
                sb.append("<p>").append(inline(escapeHtml(buf.toString().trim()))).append("</p>\n")
                buf.setLength(0)
            }
        }
        val para = StringBuilder()

        while (i < lines.size) {
            val raw = lines[i]
            val line = raw

            // fenced code block
            if (line.trimStart().startsWith("```")) {
                flushParagraph(para)
                if (!inCode) { inCode = true; codeLang = line.trimStart().removePrefix("```").trim(); code.setLength(0) }
                else {
                    inCode = false
                    val cls = if (codeLang.isNotEmpty()) " class=\"language-${escapeHtml(codeLang)}\"" else ""
                    sb.append("<pre><code").append(cls).append(">")
                        .append(escapeHtml(code.toString().trimEnd('\n')))
                        .append("</code></pre>\n")
                }
                i++; continue
            }
            if (inCode) { code.append(raw).append('\n'); i++; continue }

            val trimmed = line.trim()

            // blank line
            if (trimmed.isEmpty()) { flushParagraph(para); closeList(); closeTable(); i++; continue }

            // raw HTML block (GitHub-style CSS / animations / embeds) passed through
            if (isRawHtmlBlock(line)) { flushParagraph(para); closeList(); closeTable(); sb.append(line).append('\n'); i++; continue }

            // horizontal rule
            if (Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$").matches(line)) { flushParagraph(para); closeList(); closeTable(); sb.append("<hr>\n"); i++; continue }

            // heading
            val heading = Regex("^(#{1,6})\\s+(.*?)\\s*#*\\s*$").find(line)
            if (heading != null) {
                flushParagraph(para); closeList(); closeTable()
                val level = heading.groupValues[1].length
                sb.append("<h").append(level).append(">")
                    .append(inline(escapeHtml(heading.groupValues[2]))).append("</h").append(level).append(">\n")
                i++; continue
            }

            // blockquote
            if (trimmed.startsWith(">")) {
                flushParagraph(para); closeList(); closeTable()
                sb.append("<blockquote><p>").append(inline(escapeHtml(trimmed.removePrefix(">").trim()))).append("</p></blockquote>\n")
                i++; continue
            }

            // table: header row | separator row | body rows
            if (trimmed.contains("|") && i + 1 < lines.size && Regex("^\\s*\\|?\\s*:?-{3,}").matches(lines[i + 1])) {
                flushParagraph(para); closeList()
                fun cells(row: String): List<String> = row.trim().removeSurrounding("|").split("|").map { it.trim() }
                val headers = cells(trimmed)
                sb.append("<table>\n<thead><tr>")
                headers.forEach { sb.append("<th>").append(inline(escapeHtml(it))).append("</th>") }
                sb.append("</tr></thead>\n<tbody>\n")
                inTable = true
                i += 2
                while (i < lines.size && lines[i].trim().contains("|")) {
                    val rowCells = cells(lines[i].trim())
                    sb.append("<tr>")
                    headers.indices.forEach { c -> sb.append("<td>").append(inline(escapeHtml(rowCells.getOrElse(c) { "" }))).append("</td>") }
                    sb.append("</tr>\n")
                    i++
                }
                closeTable()
                continue
            }

            // unordered list
            if (Regex("^\\s*[-*+]\\s+").containsMatchIn(line)) {
                flushParagraph(para); closeTable()
                if (listType != 'u') { closeList(); sb.append("<ul>\n"); listType = 'u' }
                sb.append("<li>").append(inline(escapeHtml(line.trim().replaceFirst(Regex("^[-*+]\\s+"), "")))).append("</li>\n")
                i++; continue
            }
            // ordered list
            if (Regex("^\\s*\\d+[.)]\\s+").containsMatchIn(line)) {
                flushParagraph(para); closeTable()
                if (listType != 'o') { closeList(); sb.append("<ol>\n"); listType = 'o' }
                sb.append("<li>").append(inline(escapeHtml(line.trim().replaceFirst(Regex("^\\d+[.)]\\s+"), "")))).append("</li>\n")
                i++; continue
            }

            // task list item
            if (Regex("^\\s*-\\s\\[[ xX]]\\s+").containsMatchIn(line)) {
                flushParagraph(para); closeTable()
                if (listType != 'u') { closeList(); sb.append("<ul>\n"); listType = 'u' }
                val checked = line.contains("[x]") || line.contains("[X]")
                val body = line.trim().replaceFirst(Regex("^-\\s\\[[ xX]]\\s+"), "")
                sb.append("<li><input type=\"checkbox\" disabled").append(if (checked) " checked" else "").append("> ")
                    .append(inline(escapeHtml(body))).append("</li>\n")
                i++; continue
            }

            closeList()
            para.append(raw).append('\n')
            i++
        }
        flushParagraph(para); closeList(); closeTable()
        if (inCode) {
            // unterminated fence: render what we have
            sb.append("<pre><code>").append(escapeHtml(code.toString())).append("</code></pre>\n")
        }
        return sb.toString()
    }

    /** GitHub-style light/dark CSS for the rendered document. */
    fun css(dark: Boolean): String {
        val bg = if (dark) "#0d1117" else "#ffffff"
        val fg = if (dark) "#e6edf3" else "#1f2328"
        val muted = if (dark) "#8b949e" else "#656d76"
        val border = if (dark) "#30363d" else "#d0d7de"
        val codeBg = if (dark) "#161b22" else "#f6f8fa"
        val link = if (dark) "#58a6ff" else "#0969da"
        return """
        :root { color-scheme: ${if (dark) "dark" else "light"}; }
        * { box-sizing: border-box; }
        body { margin: 0; padding: 16px; background: $bg; color: $fg;
               font: 16px/1.6 -apple-system, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
               word-wrap: break-word; }
        h1, h2, h3, h4, h5, h6 { margin: 24px 0 16px; font-weight: 600; line-height: 1.25; }
        h1 { font-size: 2em; border-bottom: 1px solid $border; padding-bottom: .3em; }
        h2 { font-size: 1.5em; border-bottom: 1px solid $border; padding-bottom: .3em; }
        h3 { font-size: 1.25em; }
        p, blockquote, ul, ol, table, pre { margin: 0 0 16px; }
        a { color: $link; text-decoration: none; } a:hover { text-decoration: underline; }
        code { font-family: ui-monospace, SFMono-Regular, "SF Mono", Menlo, Consolas, monospace;
               font-size: 85%; background: $codeBg; padding: .2em .4em; border-radius: 6px; }
        pre { background: $codeBg; padding: 16px; border-radius: 8px; overflow: auto; }
        pre code { background: none; padding: 0; font-size: 85%; }
        blockquote { padding: 0 1em; color: $muted; border-left: .25em solid $border; }
        ul, ol { padding-left: 2em; } li { margin-top: .25em; }
        table { border-collapse: collapse; display: block; overflow: auto; }
        th, td { border: 1px solid $border; padding: 6px 13px; }
        th { background: $codeBg; font-weight: 600; }
        tr:nth-child(2n) { background: ${if (dark) "#161b22" else "#f6f8fa"}; }
        img { max-width: 100%; }
        hr { height: 1px; border: 0; background: $border; }
        input[type=checkbox] { margin-right: .5em; }
        /* allow author animation/embeds */
        @keyframes none {}
        """.trimIndent()
    }
}

/** A WebView that renders a RichMarkdown HTML document (GitHub-style), light or dark. */
@Composable
fun RichMarkdownWebView(html: String, dark: Boolean, modifier: Modifier = Modifier) {
    val document = """
        <!doctype html><html${if (dark) " class=\"dark\"" else ""}><head>
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <style>${RichMarkdown.css(dark)}</style>
        </head><body>${html}</body></html>
    """.trimIndent()
    AndroidView(
        modifier = modifier,
        factory = { context ->
            WebView(context).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundColor(if (dark) Color.parseColor("#0d1117") else Color.WHITE)
                settings.javaScriptEnabled = false
                settings.domStorageEnabled = false
                settings.allowFileAccess = false
                settings.allowContentAccess = false
                webViewClient = object : WebViewClient() {
                    @SuppressLint("NewApi")
                    override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                        // open links externally rather than navigating the document away
                        val url = request.url.toString()
                        if (url.startsWith("http://") || url.startsWith("https://")) {
                            try {
                                context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)))
                            } catch (_: Exception) {}
                        }
                        return true
                    }
                }
                loadDataWithBaseURL("about:blank", document, "text/html", "utf-8", null)
            }
        }
    )
}
