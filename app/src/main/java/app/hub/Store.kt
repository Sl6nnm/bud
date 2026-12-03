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

    /** Atomically writes [text] to [target] via a sibling .part file + rename. */
    fun writeTextAtomic(target: File, text: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "." + target.name + "." + System.nanoTime() + ".part")
        try {
            tmp.writeText(text, Charsets.UTF_8)
            if (target.exists()) target.delete()
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } finally {
            if (tmp.exists()) tmp.delete()
        }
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

    /** Copies a shared URI into Inbox atomically. Zip files are extracted into a folder named after the zip. */
    fun importUri(ctx: Context, uri: Uri): File {
        val name = displayName(ctx, uri)
        val inbox = dir(Folder.INBOX)
        val target = unique(inbox, name)
        val tmp = File(inbox, "." + target.name + "." + System.nanoTime() + ".part")
        val input = ctx.contentResolver.openInputStream(uri)
            ?: throw IllegalStateException("Cannot open $name")
        try {
            input.use { src -> tmp.outputStream().use { dst -> src.copyTo(dst) } }
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
        } catch (e: Throwable) {
            tmp.delete()
            throw e
        } finally {
            if (tmp.exists()) tmp.delete()
        }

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
        writeTextAtomic(f, text)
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
