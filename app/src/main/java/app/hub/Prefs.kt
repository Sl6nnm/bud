package app.hub

import android.content.Context
import android.content.SharedPreferences

object Prefs {
    private lateinit var sp: SharedPreferences

    fun init(ctx: Context) {
        sp = ctx.getSharedPreferences("hub", Context.MODE_PRIVATE)
    }

    var apiKey: String
        get() = sp.getString("key", "") ?: ""
        set(v) {
            sp.edit().putString("key", v.trim()).apply()
        }

    var model: String
        get() = sp.getString("model", "openrouter/auto") ?: "openrouter/auto"
        set(v) {
            sp.edit().putString("model", v.trim()).apply()
        }

    var prompt: String
        get() = sp.getString("prompt", DEFAULT_PROMPT) ?: DEFAULT_PROMPT
        set(v) {
            sp.edit().putString("prompt", v).apply()
        }

    /** When true, files shared to Hub are sent to the AI automatically. Default: off. */
    var autoSend: Boolean
        get() = sp.getBoolean("auto", false)
        set(v) {
            sp.edit().putBoolean("auto", v).apply()
        }

    const val DEFAULT_PROMPT = "Summarize the key points, then list action items and open questions."
}
