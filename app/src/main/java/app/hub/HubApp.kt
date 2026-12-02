package app.hub

import android.app.Application
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlin.concurrent.thread

class HubApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Prefs.init(this)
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
}
