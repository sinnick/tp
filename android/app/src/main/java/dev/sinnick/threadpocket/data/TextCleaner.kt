package dev.sinnick.threadpocket.data

/** Turns the server's markdown into plain text a TTS engine can read well. */
object TextCleaner {
    private val image = Regex("!\\[[^]]*]\\([^)]*\\)")
    private val link = Regex("\\[([^]]*)]\\([^)]*\\)")
    private val url = Regex("https?://\\S+|\\bpic\\.x\\.com/\\S+")
    private val emphasis = Regex("(\\*\\*|__|\\*|_|`)")
    private val metaLine = Regex("^\\*[^*]+\\*\\s*·\\s*\\[.*")
    private val listMarker = Regex("^(?:[-*+]|\\d+[.)])\\s+")
    private val spaces = Regex("[ \\t]+")
    private val quotePrefix = Regex("^(?:>\\s?)+")
    private val replyHeader = Regex("^\\*\\*(.+?)\\*\\*\\s*\\(@(\\w+)\\).*$")

    fun forSpeech(a: Article): String {
        val out = StringBuilder()
        out.append(sentence(a.displayTitle)).append("\n\n")
        if (a.byline.isNotBlank()) out.append(sentence(a.byline)).append("\n\n")

        var skippedTitle = false
        val para = StringBuilder()
        fun flush() {
            val p = para.toString().trim()
            if (p.isNotEmpty()) out.append(p).append("\n\n")
            para.clear()
        }

        for (raw in a.content.lineSequence()) {
            var line = raw.trim()
            if (line.isEmpty() || line == "---" || line == "***") { flush(); continue }
            if (metaLine.containsMatchIn(line)) continue
            line = image.replace(line, "")
            if (line.isBlank()) continue

            if (line.startsWith("#")) {
                flush()
                val h = line.trimStart('#').trim()
                if (!skippedTitle) { skippedTitle = true; continue } // first heading == title
                out.append(sentence(inline(h))).append("\n\n")
                continue
            }
            if (line.startsWith(">")) {
                line = quotePrefix.replace(line, "").trim()
                if (line.isEmpty()) { flush(); continue }
                val reply = replyHeader.matchEntire(line)
                if (reply != null) {
                    flush()
                    out.append("Responde ").append(sentence(inline(reply.groupValues[1]))).append("\n\n")
                    continue
                }
            }
            if (listMarker.containsMatchIn(line)) {
                flush()
                out.append(sentence(inline(listMarker.replace(line, "")))).append("\n")
                continue
            }
            val text = inline(line)
            if (text.isNotBlank()) {
                if (para.isNotEmpty()) para.append(if (para.last().isPunct()) " " else ". ")
                para.append(text)
            }
        }
        flush()
        return out.toString().replace(Regex("\n{3,}"), "\n\n").trim()
    }

    private fun inline(s: String): String {
        var t = link.replace(s) { it.groupValues[1] }
        t = url.replace(t, "")
        t = emphasis.replace(t, "")
        return spaces.replace(t, " ").trim()
    }

    private fun Char.isPunct() = this in ".!?:;…"

    private fun sentence(s: String): String {
        val t = s.trim()
        return if (t.isEmpty() || t.last().isPunct()) t else "$t."
    }

    /** Splits on paragraph, then sentence, then word boundaries; every chunk <= max chars. */
    fun chunks(text: String, max: Int): List<String> {
        val pieces = ArrayDeque<String>()
        for (p in text.split(Regex("\n\\s*\n"))) {
            val para = p.trim()
            if (para.isEmpty()) continue
            if (para.length <= max) { pieces += para; continue }
            for (s in para.split(Regex("(?<=[.!?…])\\s+"))) {
                if (s.length <= max) pieces += s
                else s.chunked(max).forEach { pieces += it } // pathological: no punctuation
            }
        }
        val result = mutableListOf<String>()
        val cur = StringBuilder()
        for (piece in pieces) {
            if (cur.isNotEmpty() && cur.length + 2 + piece.length > max) {
                result += cur.toString(); cur.clear()
            }
            if (cur.isNotEmpty()) cur.append("\n\n")
            cur.append(piece)
        }
        if (cur.isNotEmpty()) result += cur.toString()
        return result
    }

    /** Very rough language guess so the device TTS picks a matching voice. */
    fun looksSpanish(text: String): Boolean {
        val s = text.lowercase()
        val es = Regex("\\b(el|los|las|que|una|para|con|por|del|como|pero|más)\\b").findAll(s).count()
        val en = Regex("\\b(the|and|of|to|that|for|with|you|this|is|are)\\b").findAll(s).count()
        return es > en
    }
}
