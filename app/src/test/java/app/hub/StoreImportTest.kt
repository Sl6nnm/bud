package app.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class StoreImportTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Before
    fun setUp() {
        Store.root = tmp.newFolder("hub")
        Folder.values().forEach { Store.dir(it).mkdirs() }
    }

    @Test
    fun zipImportKeepsArchiveAndExtractsDerivedFiles() {
        val result = Store.importStream(
            "sample.zip",
            zipBytes("a.txt" to "hello", "dir/b.txt" to "world").inputStream(),
        )

        assertTrue(result.original.exists())
        assertEquals("sample.zip", result.original.name)
        assertTrue(Store.isOriginal(result.original))
        assertEquals(2, result.derived.size)
        assertTrue(result.derived.all { it.exists() })
        assertTrue(result.derived.none { Store.isOriginal(it) })
        assertTrue(result.derived.all { it.path.contains("AI/Extracted") })
        assertEquals("hello", result.derived.first { it.name == "a.txt" }.readText())
        assertNotNull(result.note)
    }

    @Test
    fun brokenZipKeepsArchiveAndCreatesNoDerivedFiles() {
        val result = Store.importStream(
            "broken.zip",
            "not a zip".toByteArray(Charsets.UTF_8).inputStream(),
        )

        assertTrue(result.original.exists())
        assertTrue(result.derived.isEmpty())
        assertNotNull(result.note)
    }

    @Test
    fun traversalZipKeepsArchiveAndExtractsNothing() {
        val result = Store.importStream(
            "evil.zip",
            zipBytes("../escape.txt" to "bad").inputStream(),
        )

        assertTrue(result.original.exists())
        assertTrue(result.derived.isEmpty())
        assertFalse(File(Store.dir(Folder.INBOX), "../escape.txt").canonicalFile.exists())
    }

    @Test
    fun refusesToOverwriteInboxOriginal() {
        val inbox = Store.dir(Folder.INBOX)
        val original = File(inbox, "original.txt").apply { writeText("keep me") }

        val error = runCatching { Store.writeTextAtomic(original, "changed") }.exceptionOrNull()

        assertTrue(error is IllegalArgumentException)
        assertEquals("keep me", original.readText())
    }

    @Test
    fun linkLogIsDerivedAndNeverAppendsToInboxOriginal() {
        val inboxLinks = File(Store.dir(Folder.INBOX), "links.txt").apply {
            writeText("imported original")
        }

        Downloader.saveLink("https://example.com")

        assertEquals("imported original", inboxLinks.readText())
        val log = File(Store.dir(Folder.AI), "links.txt")
        assertTrue(log.exists())
        assertTrue(log.readText().contains("https://example.com"))
    }

    @Test
    fun dangerousDisplayNameStaysInsideInbox() {
        val result = Store.importStream("..", "hello".toByteArray(Charsets.UTF_8).inputStream())

        assertTrue(result.original.exists())
        assertTrue(Store.isOriginal(result.original))
        assertEquals("file", result.original.name)
    }

    @Test
    fun nonZipStaysInInboxAsOriginal() {
        val result = Store.importStream(
            "note.txt",
            "hello".toByteArray(Charsets.UTF_8).inputStream(),
        )

        assertTrue(result.original.exists())
        assertTrue(Store.isOriginal(result.original))
        assertTrue(result.derived.isEmpty())
        assertNull(result.note)
    }

    @Test
    fun importAtLimitSucceeds() {
        val result = Store.importStream("bounded.txt", byteArrayOf(1, 2, 3).inputStream(), 3)
        assertEquals(3L, result.original.length())
    }

    @Test
    fun oversizedImportLeavesNoPartialFile() {
        val error = runCatching {
            Store.importStream("oversized.txt", byteArrayOf(1, 2, 3, 4).inputStream(), 3)
        }.exceptionOrNull()
        assertTrue(error is java.io.IOException)
        assertTrue(Store.dir(Folder.INBOX).listFiles()!!.isEmpty())
    }

    private fun zipBytes(vararg entries: Pair<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { out ->
            for ((entryName, content) in entries) {
                out.putNextEntry(ZipEntry(entryName))
                out.write(content.toByteArray(Charsets.UTF_8))
                out.closeEntry()
            }
        }
        return bytes.toByteArray()
    }
}
