package app.hub

import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class BundleIsolationTest {
    @get:Rule
    val tmp = TemporaryFolder()

    @Before
    fun setUp() {
        Store.root = tmp.newFolder("hub")
        Folder.values().forEach { Store.dir(it).mkdirs() }
    }

    @Test
    fun secondBundleDoesNotDeleteFirstBundle() {
        val inbox = Store.dir(Folder.INBOX)
        val a = File(inbox, "a.txt").apply { writeText("alpha") }
        val b = File(inbox, "b.txt").apply { writeText("beta") }

        val first = Convert.bundle(listOf(a), 10_000)
        val second = Convert.bundle(listOf(b), 10_000)

        assertTrue(first.parts.isNotEmpty())
        assertTrue(second.parts.isNotEmpty())
        assertTrue(first.parts.all { it.exists() })
        assertTrue(second.parts.all { it.exists() })
        assertTrue(first.parts.any { it.readText().contains("alpha") })
        assertTrue(second.parts.any { it.readText().contains("beta") })
        assertNotEquals(first.parts[0].parentFile, second.parts[0].parentFile)
    }
}
