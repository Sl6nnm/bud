package app.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class AtomicTextTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun replacesExistingContentWithoutLeavingPartFiles() {
        val target = File(tmp.root, "note.txt")

        AtomicText.write(target, "first")
        AtomicText.write(target, "second")

        assertEquals("second", target.readText())
        val leftovers = tmp.root.listFiles().orEmpty().filter { it.name.endsWith(".part") }
        assertTrue(leftovers.isEmpty())
    }

    @Test
    fun createsParentDirectories() {
        val target = File(tmp.root, "a/b/c.txt")

        AtomicText.write(target, "nested")

        assertEquals("nested", target.readText())
        assertTrue(target.parentFile!!.isDirectory)
    }
}
