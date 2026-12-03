package app.hub

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class TermuxResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val requestId = intent.getStringExtra(TermuxTool.EXTRA_REQUEST_ID) ?: return
        val extras = intent.extras ?: return
        TermuxTool.deliver(requestId, extras)
    }
}
