package app.hub

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object OpenRouter {
    /** Sends [prompt] + [context] to OpenRouter and returns the model's reply or throws. */
    fun ask(model: String, prompt: String, context: String): String {
        val key = Prefs.apiKey
        if (key.isBlank()) throw IllegalStateException("No OpenRouter API key set (Settings tab)")

        val message = JSONObject().put("role", "user").put("content", prompt + "\n\n" + context)
        val body = JSONObject()
            .put("model", model)
            .put("messages", JSONArray().put(message))

        val conn = URL("https://openrouter.ai/api/v1/chat/completions").openConnection() as HttpURLConnection
        conn.requestMethod = "POST"
        conn.doOutput = true
        conn.connectTimeout = 20000
        conn.readTimeout = 180000
        conn.setRequestProperty("Authorization", "Bearer $key")
        conn.setRequestProperty("Content-Type", "application/json")
        conn.setRequestProperty("X-Title", "Hub")
        conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
        conn.disconnect()

        val json = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw IllegalStateException("HTTP $code: " + text.take(200))
        }
        val content = json.optJSONArray("choices")
            ?.optJSONObject(0)
            ?.optJSONObject("message")
            ?.optString("content", "") ?: ""
        if (content.isNotBlank()) return content
        val err = json.optJSONObject("error")?.optString("message", "") ?: ""
        throw IllegalStateException(if (err.isNotBlank()) err else "HTTP $code (empty reply)")
    }
}
