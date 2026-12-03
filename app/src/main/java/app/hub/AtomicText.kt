package app.hub

import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Replaces a text file without first deleting the previous version. */
object AtomicText {
    fun write(target: File, text: String) {
        val parent = target.parentFile
            ?: throw IllegalArgumentException("Target has no parent: $target")
        parent.mkdirs()
        val tmp = File(parent, "." + target.name + "." + System.nanoTime() + ".part")
        try {
            tmp.writeText(text, Charsets.UTF_8)
            moveReplacing(tmp, target)
        } finally {
            if (tmp.exists()) tmp.delete()
        }
    }

    private fun moveReplacing(src: File, target: File) {
        val from = src.toPath()
        val to = target.toPath()
        try {
            Files.move(
                from,
                to,
                StandardCopyOption.ATOMIC_MOVE,
                StandardCopyOption.REPLACE_EXISTING,
            )
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(from, to, StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
