package app.hub

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import org.jsoup.Jsoup
import java.io.File

object Downloader {
    @Volatile
    var ready = false

    @Volatile
    var initError: String? = null

    private fun awaitReady() {
        var waited = 0
        while (!ready && initError == null && waited < 120) {
            Thread.sleep(500)
            waited++
        }
        if (!ready) throw IllegalStateException(initError ?: "Downloader is still starting, try again in a moment")
    }

    /** Downloads video (mp4, up to 1080p) or audio (mp3) into the Downloads folder. */
    fun media(url: String, audio: Boolean, onProgress: (String) -> Unit): String {
        awaitReady()
        val out = Store.dir(Folder.DOWNLOADS)
        val before = out.list()?.toSet() ?: emptySet()

        val req = YoutubeDLRequest(url)
        req.addOption("--no-playlist")
        req.addOption("-o", out.absolutePath + "/%(title).120B.%(ext)s")
        if (audio) {
            req.addOption("-x")
            req.addOption("--audio-format", "mp3")
            req.addOption("--audio-quality", "0")
        } else {
            req.addOption("-f", "bv*[height<=1080]+ba/b[height<=1080]/b")
            req.addOption("--merge-output-format", "mp4")
        }

        YoutubeDL.getInstance().execute(req, null) { progress, _, line ->
            onProgress(progress.toInt().toString() + "%  " + line)
        }

        val added = out.list()?.filter { it !in before } ?: emptyList()
        return added.firstOrNull { !it.endsWith(".part") && !it.endsWith(".ytdl") } ?: "download finished"
    }

    /** Updates the bundled yt-dlp (sites change often; do this when downloads start failing). */
    fun update(ctx: Context): String {
        awaitReady()
        val status = YoutubeDL.getInstance().updateYoutubeDL(ctx, YoutubeDL.UpdateChannel.STABLE)
        return status?.toString() ?: "done"
    }

    /** Fetches a web page and saves its readable text as Markdown in Inbox. */
    fun article(url: String): File {
        val doc = Jsoup.connect(url)
            .userAgent("Mozilla/5.0 (Linux; Android 14)")
            .timeout(20000)
            .get()
        val title = doc.title()
        val md = "# " + title + "\n\nSource: " + url + "\n\n" + Convert.htmlToMd(doc)
        if (md.length < 150) throw IllegalStateException("No readable article text (the page may need JavaScript)")
        val slug = url.replace(Regex("^https?://"), "")
            .replace(Regex("[^A-Za-z0-9]+"), "_")
            .trim('_')
            .take(60)
        val f = Store.unique(Store.dir(Folder.INBOX), "web_$slug.md")
        Store.writeTextAtomic(f, md)
        return f
    }

    fun saveLink(url: String) {
        // App-owned link log is derived data; keep it out of Inbox so it can never
        // append to an imported original that happens to be named links.txt.
        val f = File(Store.dir(Folder.AI), "links.txt")
        val previous = if (f.exists()) f.readText() else ""
        Store.writeTextAtomic(f, previous + url + "\n")
    }
}
