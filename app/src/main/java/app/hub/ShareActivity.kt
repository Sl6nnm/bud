package app.hub

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.IntentCompat
import java.io.File

/** Receives anything shared from other apps: files, several files, text and links. */
class ShareActivity : ComponentActivity() {
    private var url by mutableStateOf<String?>(null)
    private var imported by mutableStateOf<List<File>>(emptyList())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handle(intent)
        setContent {
            HubTheme {
                ShareScreen(
                    url = url,
                    imported = imported,
                    onOpen = {
                        startActivity(Intent(this@ShareActivity, MainActivity::class.java))
                        finish()
                    },
                    onClose = { finish() },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        url = null
        imported = emptyList()
        handle(intent)
    }

    private fun handle(intent: Intent) {
        if (intent.action != Intent.ACTION_SEND && intent.action != Intent.ACTION_SEND_MULTIPLE) {
            Hub.say("Unsupported share action")
            return
        }
        val uris = ArrayList<Uri>()
        if (intent.action == Intent.ACTION_SEND) {
            val u = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            if (u != null) uris.add(u)
        } else if (intent.action == Intent.ACTION_SEND_MULTIPLE) {
            val list = IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)
            if (list != null) uris.addAll(list)
        }
        if (uris.size > 20 || uris.any { it.scheme != "content" }) {
            Hub.say("Share rejected: unsupported URI or more than 20 files")
            return
        }
        val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString()
        if (text != null && text.length > 1_000_000) {
            Hub.say("Shared text exceeds size limit")
            return
        }
        val app = applicationContext

        if (uris.isNotEmpty()) {
            Hub.job(this, "Import") {
                val results = ArrayList<ImportResult>()
                for (u in uris) results.add(Store.importUri(app, u))
                val files = results.map { it.original }
                imported = files
                val extracted = results.sumOf { it.derived.size }
                val suffix = if (extracted > 0) " (extracted $extracted file(s) to AI/Extracted)" else ""
                Hub.say("✓ Saved " + files.size + " item(s) to Inbox" + suffix)
                results.mapNotNull { it.note }.forEach { Hub.say("• " + it) }
            }
        } else if (text != null && text.isNotBlank()) {
            val m = Regex("https?://[^\\s\"<>]+").find(text)
            if (m != null) {
                url = m.value
            } else {
                Hub.job(this, "Note") {
                    val f = Store.saveNote(text, Hub.stamp())
                    imported = listOf(f)
                    Hub.say("✓ Saved note to Inbox")
                }
            }
        }
    }
}
