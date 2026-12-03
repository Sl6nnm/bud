package app.hub

import android.app.Application
import android.os.Build
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import java.io.File
import kotlin.concurrent.thread

class HubApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
        logCrashes()
        Store.init(this)
        PDFBoxResourceLoader.init(this)
        val app = this
        thread {
            try {
                YoutubeDL.getInstance().init(app)
                FFmpeg.getInstance().init(app)
                Downloader.ready = true
            } catch (e: Throwable) {
                Downloader.initError = e.message ?: e.toString()
            }
        }
    }

    private fun logCrashes() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                val inbox = File(filesDir, "hub/Inbox").apply { mkdirs() }
                File(inbox, "crash_" + System.currentTimeMillis() + ".txt").writeText(
                    Build.MODEL + ", Android " + Build.VERSION.RELEASE + "\nthread: " + thread.name + "\n\n" +
                        error.stackTraceToString(),
                )
            } catch (_: Throwable) {
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
