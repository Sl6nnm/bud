package app.hub

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class HubPathsTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Test
    fun acceptsDescendantsAndRejectsSiblingsAndEscapes() {
        val parent = tmp.newFolder("Inbox")
        val child = File(parent, "a.txt")
        val sibling = File(tmp.root, "Inbox2/a.txt")
        val escape = File(parent, "../escape.txt")

        assertTrue(HubPaths.isUnder(parent, child))
        assertFalse(HubPaths.isUnder(parent, sibling))
        assertFalse(HubPaths.isUnder(parent, escape))
    }
}
