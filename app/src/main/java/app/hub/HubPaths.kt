package app.hub

import java.io.File
import java.io.IOException

object HubPaths {
    /** True when [child] is [parent] itself or a canonical descendant of it. */
    fun isUnder(parent: File, child: File): Boolean {
        val base = canonical(parent)
        val target = canonical(child)
        return target == base || target.path.startsWith(base.path + File.separator)
    }

    private fun canonical(file: File): File =
        try {
            file.canonicalFile
        } catch (_: IOException) {
            file.absoluteFile
        }
}
