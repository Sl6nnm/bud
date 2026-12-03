package app.hub

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.parser.Parser
import java.io.File
import java.util.zip.ZipFile

/** Turns files into AI-friendly Markdown/text. Originals are never modified. */
object Convert {
    private const val MAX_FILE = 25L * 1024 * 1024

    class Result(val parts: List<File>, val files: Int, val skipped: List<String>)

    fun looksText(f: File): Boolean {
        if (!f.isFile) return false
        if (f.length() == 0L) return true
        val buf = ByteArray(4096)
        val n = f.inputStream().use { it.read(buf) }
        if (n <= 0) return false
        for (i in 0 until n) {
            if (buf[i].toInt() == 0) return false
        }
        return true
    }

    fun toText(f: File): String? {
        if (!f.isFile || f.length() > MAX_FILE) return null
        return try {
            val ext = f.extension.lowercase()
            val text: String? = when (ext) {
                "pdf" -> pdf(f)
                "docx" -> docx(f)
                "html", "htm" -> htmlToMd(Jsoup.parse(f, "UTF-8"))
                "md", "txt", "log" -> squeeze(f.readText())
                else -> if (looksText(f)) "```" + ext + "\n" + f.readText() + "\n```" else null
            }
            if (text != null && text.isNotBlank()) text else null
        } catch (e: Throwable) {
            null
        }
    }

    private fun squeeze(s: String): String = s.replace(Regex("\n{3,}"), "\n\n").trim()

    private fun pdf(f: File): String? =
        PDDocument.load(f).use { doc -> PDFTextStripper().getText(doc) }

    private fun docx(f: File): String? {
        ZipFile(f).use { z ->
            val entry = z.getEntry("word/document.xml") ?: return null
            val xml = z.getInputStream(entry).bufferedReader().use { it.readText() }
            val t = xml
                .replace("</w:p>", "\n")
                .replace(Regex("<w:tab\\s*/>"), "\t")
                .replace(Regex("<w:br[^>]*/>"), "\n")
                .replace(Regex("<[^>]+>"), "")
            return squeeze(Parser.unescapeEntities(t, false))
        }
    }

    fun htmlToMd(doc: Document): String {
        doc.select("script,style,nav,footer,aside,form,noscript,svg,iframe").remove()
        val root = doc.selectFirst("article") ?: doc.selectFirst("main") ?: doc.body() ?: return ""
        val sb = StringBuilder()
        for (el in root.select("h1,h2,h3,h4,h5,h6,p,li,pre,blockquote")) {
            val t = el.text().trim()
            if (t.isEmpty()) continue
            when (el.tagName()) {
                "h1" -> sb.append("# ")
                "h2" -> sb.append("## ")
                "h3", "h4", "h5", "h6" -> sb.append("### ")
                "li" -> sb.append("- ")
                "blockquote" -> sb.append("> ")
                "pre" -> {
                    sb.append("```\n").append(el.wholeText().trim()).append("\n```\n\n")
                    continue
                }
            }
            sb.append(t).append("\n\n")
        }
        return sb.toString().trim()
    }

    /**
     * Bundles [inputs] (files or folders) into AI-ready Markdown parts of at most [partBytes]
     * bytes (UTF-8 safe). Each call writes a new `AI/Prepared/bundle_*` folder, so one bundle
     * never deletes another operation's output.
     */
    fun bundle(inputs: List<File>, partBytes: Int): Result {
        val all = ArrayList<File>()
        for (i in inputs) {
            if (i.isDirectory) {
                all.addAll(
                    i.walkTopDown()
                        .filter { it.isFile && !it.name.startsWith(".") && !it.name.startsWith("crash_") }
                        .sortedBy { it.path }
                        .toList(),
                )
            } else if (!i.name.startsWith("crash_")) {
                all.add(i)
            }
        }
        val manifest = StringBuilder()
        val body = StringBuilder()
        val skipped = ArrayList<String>()
        var n = 0
        for (f in all) {
            val t = toText(f)
            if (t == null) {
                skipped.add(f.name)
                continue
            }
            n++
            val rel = try {
                f.relativeTo(Store.root).path
            } catch (e: Exception) {
                f.name
            }
            manifest.append("- `").append(rel).append("`\n")
            body.append("\n\n## File: ").append(rel).append("\n\n").append(t).append("\n")
        }
        if (n == 0) return Result(emptyList(), 0, skipped)

        val text = "# AI Context Bundle ($n files)\n\n### Included Files\n" + manifest + "\n---\n" + body
        val chunks = chunk(text, partBytes)
        val width = maxOf(2, (chunks.size - 1).toString().length)
        val bundleDir = Store.unique(
            Store.preparedDir(),
            "bundle_" + System.currentTimeMillis(),
        )
        bundleDir.mkdirs()
        val staged = ArrayList<Pair<File, File>>()
        try {
            for ((idx, c) in chunks.withIndex()) {
                val finalName = "part_" + idx.toString().padStart(width, '0') + ".md"
                val tmp = File(bundleDir, "." + finalName + ".part")
                val dst = File(bundleDir, finalName)
                tmp.writeText(c, Charsets.UTF_8)
                staged.add(tmp to dst)
            }
        } catch (e: Throwable) {
            staged.forEach { (tmp, _) -> tmp.delete() }
            bundleDir.deleteRecursively()
            throw e
        }
        val parts = ArrayList<File>()
        try {
            for ((tmp, dst) in staged) {
                if (!tmp.renameTo(dst)) {
                    tmp.copyTo(dst, overwrite = true)
                    tmp.delete()
                }
                parts.add(dst)
            }
        } catch (e: Throwable) {
            bundleDir.deleteRecursively()
            throw e
        }
        return Result(parts, n, skipped)
    }

    private fun utf8Len(cp: Int): Int = when {
        cp < 0x80 -> 1
        cp < 0x800 -> 2
        cp < 0x10000 -> 3
        else -> 4
    }

    /** Splits text into chunks of at most [max] UTF-8 bytes, preferring line boundaries. */
    fun chunk(text: String, max: Int): List<String> {
        val limit = maxOf(1000, max)
        val parts = ArrayList<String>()
        var cur = StringBuilder()
        var curBytes = 0
        for (line in text.lineSequence()) {
            val b = line.toByteArray(Charsets.UTF_8).size + 1
            if (b > limit) {
                if (cur.isNotEmpty()) {
                    parts.add(cur.toString())
                    cur = StringBuilder()
                    curBytes = 0
                }
                val piece = StringBuilder()
                var pieceBytes = 0
                var i = 0
                while (i < line.length) {
                    val cp = line.codePointAt(i)
                    val len = utf8Len(cp)
                    if (pieceBytes + len > limit) {
                        parts.add(piece.toString())
                        piece.setLength(0)
                        pieceBytes = 0
                    }
                    piece.appendCodePoint(cp)
                    pieceBytes += len
                    i += Character.charCount(cp)
                }
                if (piece.isNotEmpty()) {
                    cur.append(piece).append('\n')
                    curBytes = pieceBytes + 1
                }
                continue
            }
            if (curBytes + b > limit) {
                parts.add(cur.toString())
                cur = StringBuilder()
                curBytes = 0
            }
            cur.append(line).append('\n')
            curBytes += b
        }
        if (cur.isNotEmpty()) parts.add(cur.toString())
        return parts
    }
}
