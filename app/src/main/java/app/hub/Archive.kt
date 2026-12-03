package app.hub

import java.io.File
import java.util.zip.ZipFile

/**
 * Safe ZIP extraction with path-traversal checks and resource limits.
 * The source archive is never modified or deleted.
 */
object Archive {
    data class Limits(
        val maxEntries: Int = 2_000,
        val maxEntryBytes: Long = 50L * 1024 * 1024,
        val maxTotalBytes: Long = 200L * 1024 * 1024,
        val maxCompressionRatio: Long = 100,
    )

    class UnsafeArchiveException(message: String) : Exception(message)

    fun extract(src: File, destDir: File, limits: Limits = Limits()) {
        val base = destDir.canonicalFile
        if (base.exists() && base.list()?.isNotEmpty() == true) {
            throw UnsafeArchiveException("Destination is not empty: $destDir")
        }
        base.mkdirs()
        try {
            ZipFile(src).use { zip ->
                if (zip.size() > limits.maxEntries) {
                    throw UnsafeArchiveException(
                        "Too many entries: ${zip.size()} > ${limits.maxEntries}",
                    )
                }
                var total = 0L
                val seen = HashSet<String>()
                val entries = zip.entries()
                while (entries.hasMoreElements()) {
                    val entry = entries.nextElement()
                    val entryName = entry.name
                    if (entryName.isNullOrBlank()) {
                        throw UnsafeArchiveException("Blank entry name")
                    }
                    if (entryName.startsWith("/") || entryName.startsWith("\\") ||
                        (entryName.length > 1 && entryName[1] == ':')
                    ) {
                        throw UnsafeArchiveException("Absolute entry path: $entryName")
                    }
                    if (entry.isDirectory || isJunk(entryName)) continue

                    val out = File(base, entryName)
                    val canonical = out.canonicalFile
                    if (!canonical.path.startsWith(base.path + File.separator)) {
                        throw UnsafeArchiveException("Entry escapes destination: $entryName")
                    }
                    if (!seen.add(canonical.path)) {
                        throw UnsafeArchiveException("Duplicate entry: $entryName")
                    }
                    if (entry.size > limits.maxEntryBytes) {
                        throw UnsafeArchiveException("Entry too large: $entryName")
                    }
                    if (entry.size > 0 && entry.compressedSize > 0 &&
                        entry.size / entry.compressedSize > limits.maxCompressionRatio
                    ) {
                        throw UnsafeArchiveException("Suspicious compression ratio: $entryName")
                    }

                    var written = 0L
                    canonical.parentFile?.mkdirs()
                    zip.getInputStream(entry).use { input ->
                        canonical.outputStream().buffered().use { output ->
                            val buffer = ByteArray(8 * 1024)
                            while (true) {
                                val n = input.read(buffer)
                                if (n < 0) break
                                written += n
                                total += n
                                if (written > limits.maxEntryBytes) {
                                    throw UnsafeArchiveException("Entry exceeds size limit: $entryName")
                                }
                                if (total > limits.maxTotalBytes) {
                                    throw UnsafeArchiveException("Archive exceeds total size limit")
                                }
                                output.write(buffer, 0, n)
                            }
                        }
                    }
                }
            }
        } catch (e: Throwable) {
            destDir.deleteRecursively()
            throw e
        }
    }

    private fun isJunk(name: String): Boolean =
        name.startsWith("__MACOSX/") || name == "__MACOSX" ||
            name.endsWith(".DS_Store") || name.endsWith("Thumbs.db")
}
