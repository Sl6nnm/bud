package app.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArchiveTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun extractsNormalArchive() {
        val src = zip("normal.zip", "a.txt" to "hello", "dir/b.txt" to "world")
        val dest = File(tmp.root, "out")

        Archive.extract(src, dest)

        assertEquals("hello", File(dest, "a.txt").readText())
        assertEquals("world", File(dest, "dir/b.txt").readText())
    }

    @Test
    fun rejectsPathTraversalAndLeavesNothingOutsideDestination() {
        val src = zip("evil.zip", "../escape.txt" to "bad")
        val dest = File(tmp.root, "out")

        assertThrows(Archive.UnsafeArchiveException::class.java) {
            Archive.extract(src, dest)
        }

        assertFalse(File(tmp.root, "escape.txt").exists())
        assertFalse(dest.exists())
    }

    @Test
    fun rejectsAbsoluteEntryPath() {
        val src = zip("absolute.zip", "/abs.txt" to "bad")

        assertThrows(Archive.UnsafeArchiveException::class.java) {
            Archive.extract(src, File(tmp.root, "out"))
        }
    }

    @Test
    fun rejectsTooManyEntries() {
        val src = zip("many.zip", "a" to "1", "b" to "2", "c" to "3")

        assertThrows(Archive.UnsafeArchiveException::class.java) {
            Archive.extract(src, File(tmp.root, "out"), Archive.Limits(maxEntries = 2))
        }
    }

    @Test
    fun rejectsOversizedEntry() {
        val src = zip("large.zip", "a.txt" to "12345")

        assertThrows(Archive.UnsafeArchiveException::class.java) {
            Archive.extract(
                src,
                File(tmp.root, "out"),
                Archive.Limits(maxEntryBytes = 4),
            )
        }
    }

    @Test
    fun rejectsOversizedTotal() {
        val src = zip("total.zip", "a" to "123", "b" to "456")

        assertThrows(Archive.UnsafeArchiveException::class.java) {
            Archive.extract(
                src,
                File(tmp.root, "out"),
                Archive.Limits(maxTotalBytes = 4),
            )
        }
    }

    @Test
    fun rejectsSuspiciousCompressionRatio() {
        val src = zip("ratio.zip", "a.txt" to "a".repeat(10_000))

        assertThrows(Archive.UnsafeArchiveException::class.java) {
            Archive.extract(
                src,
                File(tmp.root, "out"),
                Archive.Limits(maxCompressionRatio = 2),
            )
        }
    }

    @Test
    fun cleansPartialOutputAndKeepsSourceArchive() {
        val src = zip("partial.zip", "ok.txt" to "ok", "../bad.txt" to "bad")
        val before = src.readBytes()
        val dest = File(tmp.root, "out")

        assertThrows(Archive.UnsafeArchiveException::class.java) {
            Archive.extract(src, dest)
        }

        assertFalse(dest.exists())
        assertTrue(src.exists())
        assertTrue(before.contentEquals(src.readBytes()))
    }

    private fun zip(name: String, vararg entries: Pair<String, String>): File {
        val file = File(tmp.root, name)
        ZipOutputStream(file.outputStream()).use { out ->
            for ((entryName, content) in entries) {
                out.putNextEntry(ZipEntry(entryName))
                out.write(content.toByteArray(Charsets.UTF_8))
                out.closeEntry()
            }
        }
        return file
    }
}
