package app.hub

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files

enum class Folder(val dirName: String) {
    INBOX("Inbox"),
    AI("AI"),
    ANSWERS("Answers"),
    DOWNLOADS("Downloads"),
}

data class ImportResult(
    val original: File,
    val derived: List<File> = emptyList(),
    val note: String? = null,
)

object Store {
    lateinit var root: File

    fun init(ctx: Context) {
        root = File(ctx.filesDir, "hub")
        Folder.values().forEach { dir(it).mkdirs() }
    }

    fun dir(f: Folder): File = File(root, f.dirName)

    fun preparedDir(): File = File(dir(Folder.AI), "Prepared").apply { mkdirs() }

    fun extractedDir(): File = File(dir(Folder.AI), "Extracted").apply { mkdirs() }

    /** True for every file imported or created directly in Inbox. */
    fun isOriginal(file: File): Boolean = HubPaths.isUnder(dir(Folder.INBOX), file)

    fun list(f: Folder): List<File> =
        dir(f).walkTopDown()
            .filter { it.isFile && !it.name.startsWith(".") }
            .sortedByDescending { it.lastModified() }
            .toList()

    fun rel(f: Folder, file: File): String = file.relativeTo(dir(f)).path

    /**
     * Replaces [target] via a sibling temporary file and an atomic rename where supported.
     * Refuses to overwrite an existing Inbox original as a final safety net.
     */
    fun writeTextAtomic(target: File, text: String) {
        require(!(target.exists() && isOriginal(target))) {
            "Refusing to overwrite original: ${target.name}"
        }
        AtomicText.write(target, text)
    }

    /** Returns a File in [dir] that does not exist yet (name, name_1, name_2 ...). */
    fun unique(dir: File, name: String): File {
        dir.mkdirs()
        var out = File(dir, name)
        if (!out.exists()) return out
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 1
        while (out.exists()) {
            out = File(dir, base + "_" + i + ext)
            i++
        }
        return out
    }

    private fun displayName(ctx: Context, uri: Uri): String {
        ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val n = c.getString(0)
                if (!n.isNullOrBlank()) return n.replace('/', '_')
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "file"
    }

    /**
     * Copies a shared URI into Inbox. A ZIP archive is copied as an original and its
     * contents are extracted as derived files into AI/Extracted. The archive is never deleted.
     */
    fun importUri(ctx: Context, uri: Uri): ImportResult {
        require(uri.scheme == "content") { "Unsupported import URI scheme" }
        val name = displayName(ctx, uri)
        val input = ctx.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Cannot open $name")
        return input.use { importStream(name, it) }
    }

    /** Testable import path: copies [input] and optionally extracts a ZIP into derived storage. */
    fun importStream(name: String, input: InputStream, maxBytes: Long = 100L * 1024 * 1024): ImportResult {
        require(maxBytes >= 0) { "Invalid import limit" }
        val cleaned = name.replace(Regex("[\\\\/\\u0000-\\u001F]"), "_").trim()
        val safeName = if (cleaned.isBlank() || cleaned == "." || cleaned == "..") "file" else cleaned
        val inbox = dir(Folder.INBOX)
        val desired = unique(inbox, safeName)
        val tmp = File(inbox, "." + desired.name + "." + System.nanoTime() + ".part")
        val original = try {
            input.use { src ->
                tmp.outputStream().use { dst ->
                    val buffer = ByteArray(8192)
                    var total = 0L
                    while (true) {
                        val count = src.read(buffer)
                        if (count < 0) break
                        if (count == 0) throw IOException("Import stream stalled")
                        if (count.toLong() > maxBytes - total) {
                            throw IOException("Import exceeds size limit")
                        }
                        dst.write(buffer, 0, count)
                        total += count
                    }
                }
            }
            moveNew(tmp, desired)
        } catch (e: Throwable) {
            tmp.delete()
            throw e
        } finally {
            if (tmp.exists()) tmp.delete()
        }

        if (!original.name.lowercase().endsWith(".zip")) {
            return ImportResult(original)
        }

        val baseName = original.name.substring(0, original.name.length - 4).ifBlank { "archive" }
        val folder = unique(extractedDir(), baseName)
        return try {
            Archive.extract(original, folder)
            val files = folder.walkTopDown().filter { it.isFile }.toList()
            ImportResult(
                original = original,
                derived = files,
                note = "Extracted ${files.size} file(s) to AI/Extracted/${folder.name}",
            )
        } catch (e: Exception) {
            folder.deleteRecursively()
            ImportResult(
                original = original,
                note = "Could not extract ${original.name}: " +
                    (e.message ?: e.javaClass.simpleName),
            )
        }
    }

    private fun moveNew(tmp: File, desired: File): File {
        var candidate = desired
        repeat(100) {
            try {
                Files.move(tmp.toPath(), candidate.toPath())
                return candidate
            } catch (_: FileAlreadyExistsException) {
                val parent = candidate.parentFile ?: dir(Folder.INBOX)
                candidate = unique(parent, candidate.name)
            }
        }
        throw IOException("Could not allocate a unique name for ${desired.name}")
    }

    fun saveNote(text: String, stamp: String): File {
        val f = unique(dir(Folder.INBOX), "note_$stamp.md")
        writeTextAtomic(f, text)
        return f
    }

    /** Creates an editable derived copy of an original text file in AI/Prepared. */
    fun derivedCopy(src: File): File {
        val dst = unique(preparedDir(), src.name)
        writeTextAtomic(dst, src.readText())
        return dst
    }
}
