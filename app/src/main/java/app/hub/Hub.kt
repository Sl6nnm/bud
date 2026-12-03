package app.hub

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class LinkMode { VIDEO, AUDIO, ARTICLE, SAVE }

/** App-wide UI state and every action the screens can trigger. */
object Hub {
    private const val ASK_LIMIT = 200_000

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val main = Handler(Looper.getMainLooper())

    val log = mutableStateListOf<String>()
    var busy by mutableIntStateOf(0)
    var rev by mutableIntStateOf(0)
    var progress by mutableStateOf("")

    fun say(s: String) {
        main.post {
            log.add(s)
            while (log.size > 30) log.removeAt(0)
        }
    }

    fun bump() {
        main.post { rev = rev + 1 }
    }

    fun stamp(): String = SimpleDateFormat("HHmmss", Locale.US).format(Date())

    /** Runs [block] on a background thread inside a foreground service. Errors are shown in the status panel. */
    fun job(ctx: Context, title: String, block: () -> Unit) {
        val app = ctx.applicationContext
        WorkService.begin(app)
        main.post { busy = busy + 1 }
        scope.launch {
            try {
                block()
            } catch (e: Throwable) {
                say("✘ " + title + ": " + (e.message ?: e.javaClass.simpleName))
            } finally {
                main.post {
                    busy = busy - 1
                    progress = ""
                }
                WorkService.end(app)
                bump()
            }
        }
    }

    fun copy(ctx: Context, text: String) {
        if (text.length > ASK_LIMIT) {
            say("Too big for the clipboard - open the file instead")
            return
        }
        val cm = ctx.applicationContext.getSystemService(ClipboardManager::class.java)
        main.post {
            try {
                cm.setPrimaryClip(ClipData.newPlainText("Hub", text))
            } catch (e: Exception) {
                // clipboard unavailable while the app is in the background
            }
        }
    }

    fun makeAiReady(ctx: Context, files: List<File>) {
        job(ctx, "AI-ready") {
            val r = Convert.bundle(files, 40_000)
            if (r.parts.isEmpty()) {
                say("Nothing extractable (audio, images and scanned PDFs are skipped)")
            } else {
                val skipped = if (r.skipped.isNotEmpty()) " (" + r.skipped.size + " skipped)" else ""
                say("✓ AI-ready: " + r.parts.size + " part(s) in the AI tab" + skipped)
                copy(ctx, r.parts[0].readText())
            }
        }
    }

    fun ask(ctx: Context, files: List<File>) {
        job(ctx, "Ask AI") { doAsk(ctx, files) }
    }

    /** Blocking; call from inside [job]. */
    fun doAsk(ctx: Context, files: List<File>) {
        val r = Convert.bundle(files, ASK_LIMIT)
        if (r.parts.isEmpty()) {
            say("Nothing to send: no extractable text (audio and images are skipped)")
            return
        }
        if (r.parts.size > 1) {
            say("Too large to send in one request (over 200 KB). Pick fewer or smaller files.")
            return
        }
        say("Asking " + Prefs.model + "...")
        val answer = OpenRouter.ask(Prefs.model, Prefs.prompt, r.parts[0].readText())
        val base = files.first().nameWithoutExtension.take(40)
        val out = Store.unique(Store.dir(Folder.ANSWERS), base + "_" + stamp() + ".md")
        Store.writeTextAtomic(out, answer)
        copy(ctx, answer)
        say("✓ Answer saved (Answers tab) and copied to the clipboard")
    }

    fun link(ctx: Context, url: String, mode: LinkMode) {
        job(ctx, "Link") {
            when (mode) {
                LinkMode.VIDEO, LinkMode.AUDIO -> {
                    say("Downloading...")
                    val name = Downloader.media(url, mode == LinkMode.AUDIO) { line ->
                        main.post { progress = line }
                    }
                    say("✓ Downloaded: " + name + " (Downloads tab)")
                }
                LinkMode.ARTICLE -> {
                    val f = Downloader.article(url)
                    say("✓ Saved article: " + f.name + " (Inbox tab)")
                }
                LinkMode.SAVE -> {
                    Downloader.saveLink(url)
                    say("✓ Link saved to Inbox/links.txt")
                }
            }
        }
    }

    fun isEditable(f: File): Boolean {
        val ext = f.extension.lowercase()
        if (ext in setOf("md", "txt", "log", "json", "csv", "xml", "yml", "yaml", "kt", "py", "sh")) {
            return f.length() < 500_000
        }
        return f.length() < 300_000 && Convert.looksText(f)
    }

    fun mime(f: File): String {
        return when (val ext = f.extension.lowercase()) {
            "md", "log", "csv", "json", "txt" -> "text/plain"
            "mp4", "m4v" -> "video/mp4"
            "mp3" -> "audio/mpeg"
            "opus", "ogg" -> "audio/ogg"
            "pdf" -> "application/pdf"
            else -> MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
        }
    }

    private fun uriFor(ctx: Context, f: File): Uri =
        FileProvider.getUriForFile(ctx, ctx.packageName + ".files", f)

    fun shareFiles(ctx: Context, files: List<File>) {
        if (files.isEmpty()) return
        try {
            val uris = ArrayList<Uri>()
            for (f in files) uris.add(uriFor(ctx, f))
            val i: Intent
            if (uris.size == 1) {
                i = Intent(Intent.ACTION_SEND)
                i.putExtra(Intent.EXTRA_STREAM, uris[0])
                i.type = mime(files[0])
            } else {
                i = Intent(Intent.ACTION_SEND_MULTIPLE)
                i.putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                i.type = "*/*"
            }
            i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            val chooser = Intent.createChooser(i, "Share")
            if (ctx !is Activity) chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.startActivity(chooser)
        } catch (e: Throwable) {
            say("✘ Share failed: " + (e.message ?: e.javaClass.simpleName))
        }
    }

    fun open(ctx: Context, f: File) {
        try {
            if (!f.exists()) {
                say("File not found: " + f.name)
                bump()
                return
            }
            val uri = uriFor(ctx, f)
            val i = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime(f))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (ctx !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            ctx.startActivity(Intent.createChooser(i, f.name))
        } catch (e: Throwable) {
            say("✘ Cannot open " + f.name + ": " + (e.message ?: e.javaClass.simpleName))
        }
    }

    /** Copies files to the phone's Downloads/Hub folder so My Files, Gallery and other apps can see them. */
    fun saveToDevice(ctx: Context, files: List<File>) {
        job(ctx, "Save") {
            if (Build.VERSION.SDK_INT < 29) {
                say("Saving to Downloads needs Android 10 or newer")
            } else {
                val resolver = ctx.applicationContext.contentResolver
                var n = 0
                for (f in files) {
                    val values = ContentValues()
                    values.put(MediaStore.Downloads.DISPLAY_NAME, f.name)
                    values.put(MediaStore.Downloads.MIME_TYPE, mime(f))
                    values.put(MediaStore.Downloads.RELATIVE_PATH, "Download/Hub")
                    val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    if (uri != null) {
                        val out = resolver.openOutputStream(uri)
                        if (out != null) {
                            out.use { o -> f.inputStream().use { it.copyTo(o) } }
                            n++
                        }
                    }
                }
                say("✓ Saved " + n + " file(s) to Downloads/Hub")
            }
        }
    }
}
