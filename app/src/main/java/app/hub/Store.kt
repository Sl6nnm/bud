package app.hub

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.util.zip.ZipInputStream

enum class Folder(val dirName: String) {
    INBOX("Inbox"),
    AI("AI"),
    ANSWERS("Answers"),
    DOWNLOADS("Downloads"),
}

object Store {
    lateinit var root: File

    fun init(ctx: Context) {
        root = File(ctx.filesDir, "hub")
        Folder.values().forEach { dir(it).mkdirs() }
    }

    fun dir(f: Folder): File = File(root, f.dirName)

    fun list(f: Folder): List<File> =
        dir(f).walkTopDown()
            .filter { it.isFile && !it.name.startsWith(".") }
            .sortedByDescending { it.lastModified() }
            .toList()

    fun rel(f: Folder, file: File): String = file.relativeTo(dir(f)).path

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

    /** Copies a shared URI into Inbox. Zip files are extracted into a folder named after the zip. */
    fun importUri(ctx: Context, uri: Uri): File {
        val name = displayName(ctx, uri)
        val inbox = dir(Folder.INBOX)
        val target = unique(inbox, name)
        val input = ctx.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Cannot open $name")
        input.use { src -> target.outputStream().use { dst -> src.copyTo(dst) } }

        if (name.lowercase().endsWith(".zip")) {
            val folder = unique(inbox, name.substring(0, name.length - 4))
            return try {
                unzip(target, folder)
                target.delete()
                folder
            } catch (e: Exception) {
                folder.deleteRecursively()
                target
            }
        }
        return target
    }

    fun saveNote(text: String, stamp: String): File {
        val f = unique(dir(Folder.INBOX), "note_$stamp.md")
        f.writeText(text)
        return f
    }

    fun unzip(src: File, destDir: File) {
        destDir.mkdirs()
        val base = destDir.canonicalPath + File.separator
        ZipInputStream(src.inputStream().buffered()).use { zin ->
            var e = zin.nextEntry
            while (e != null) {
                val entryName = e.name
                val out = File(destDir, entryName)
                val safe = out.canonicalPath.startsWith(base)
                val junk = entryName.startsWith("__MACOSX") ||
                    entryName.endsWith(".DS_Store") ||
                    entryName.endsWith("Thumbs.db")
                if (safe && !junk) {
                    if (e.isDirectory) {
                        out.mkdirs()
                    } else {
                        out.parentFile?.mkdirs()
                        out.outputStream().use { dst -> zin.copyTo(dst) }
                    }
                }
                zin.closeEntry()
                e = zin.nextEntry
            }
        }
    }
}
