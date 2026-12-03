package app.hub

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class TermuxResult(
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
    /** Termux's internal error status: Activity.RESULT_OK (-1) means no error. */
    val errCode: Int,
    val errMsg: String?,
) {
    val ok: Boolean get() = exitCode == 0 && errCode == -1
}

sealed class TermuxException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Timeout(val requestId: String) : TermuxException("Termux run timed out: $requestId")
    class TermuxMissing : TermuxException("Termux (com.termux) not installed")
    class RunCommandNotPermitted : TermuxException("com.termux.permission.RUN_COMMAND denied")
    class ResultTooLarge(val requestId: String, val bytes: Int) :
        TermuxException("Termux result exceeded 128 KB for $requestId ($bytes bytes)")
    class InvalidResult(val requestId: String) :
        TermuxException("Termux returned no result bundle for $requestId")
}

object TermuxTool {
    private const val TERMUX_PACKAGE = "com.termux"
    private const val RUN_COMMAND_ACTION = "com.termux.RUN_COMMAND"
    private const val RUN_COMMAND_SERVICE = "com.termux.app.RunCommandService"

    private const val EXTRA_PATH = "com.termux.RUN_COMMAND_PATH"
    private const val EXTRA_ARGS = "com.termux.RUN_COMMAND_ARGUMENTS"
    private const val EXTRA_WORKDIR = "com.termux.RUN_COMMAND_WORKDIR"
    private const val EXTRA_BACKGROUND = "com.termux.RUN_COMMAND_BACKGROUND"
    private const val EXTRA_SESSION = "com.termux.RUN_COMMAND_SESSION_ACTION"
    private const val EXTRA_PENDING = "com.termux.RUN_COMMAND_PENDING_INTENT"

    // TermuxConstants.TERMUX_SERVICE.EXTRA_PLUGIN_RESULT_BUNDLE
    private const val EXTRA_RESULT_BUNDLE = "result"
    const val EXTRA_REQUEST_ID = "app.hub.termux.REQUEST_ID"
    private const val MAX_RESULT_BYTES = 128 * 1024

    private val pending = ConcurrentHashMap<String, CompletableDeferred<TermuxResult>>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun isTermuxInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(TERMUX_PACKAGE, 0)
        true
    } catch (_: Exception) {
        false
    }

    /**
     * Low-level bridge only. Do not expose arbitrary paths/arguments to UI or external intents.
     * Callers must use fixed, reviewed command definitions and obtain user confirmation.
     */
    internal fun run(
        context: Context,
        path: String,
        args: List<String> = emptyList(),
        workdir: String? = null,
        background: Boolean = false,
        timeoutMs: Long = 60_000,
    ): CompletableDeferred<TermuxResult> {
        val requestId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<TermuxResult>()

        if (!isTermuxInstalled(context)) {
            deferred.completeExceptionally(TermuxException.TermuxMissing())
            return deferred
        }

        pending[requestId] = deferred
        deferred.invokeOnCompletion { pending.remove(requestId) }

        scope.launch {
            try { delay(timeoutMs) } catch (_: CancellationException) { return@launch }
            if (deferred.isActive) {
                pending.remove(requestId)
                deferred.completeExceptionally(TermuxException.Timeout(requestId))
            }
        }

        try {
            context.startService(buildIntent(context, requestId, path, args, workdir, background))
        } catch (_: SecurityException) {
            pending.remove(requestId)
            deferred.completeExceptionally(TermuxException.RunCommandNotPermitted())
        } catch (e: Exception) {
            pending.remove(requestId)
            deferred.completeExceptionally(e)
        }

        return deferred
    }

    private fun buildIntent(
        context: Context,
        requestId: String,
        path: String,
        args: List<String>,
        workdir: String?,
        background: Boolean,
    ): Intent {
        val resultIntent = Intent(context, TermuxResultReceiver::class.java)
            .putExtra(EXTRA_REQUEST_ID, requestId)
        var flags = PendingIntent.FLAG_UPDATE_CURRENT
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) flags = flags or PendingIntent.FLAG_MUTABLE
        val pendingIntent = PendingIntent.getBroadcast(context, requestId.hashCode(), resultIntent, flags)

        return Intent().apply {
            component = ComponentName(TERMUX_PACKAGE, RUN_COMMAND_SERVICE)
            action = RUN_COMMAND_ACTION
            putExtra(EXTRA_PATH, path)
            putExtra(EXTRA_ARGS, args.toTypedArray())
            if (workdir != null) putExtra(EXTRA_WORKDIR, workdir)
            putExtra(EXTRA_BACKGROUND, background)
            putExtra(EXTRA_SESSION, "0")
            putExtra(EXTRA_PENDING, pendingIntent)
        }
    }

    internal fun deliver(requestId: String, extras: Bundle) {
        val deferred = pending.remove(requestId) ?: return
        try {
            val size = estimateBytes(extras)
            if (size > MAX_RESULT_BYTES) {
                deferred.completeExceptionally(TermuxException.ResultTooLarge(requestId, size))
                return
            }

            // Termux wraps the callback payload in the outer "result" Bundle.
            val result = extras.getBundle(EXTRA_RESULT_BUNDLE)
                ?: throw TermuxException.InvalidResult(requestId)

            deferred.complete(
                TermuxResult(
                    stdout = result.getString("stdout").orEmpty(),
                    stderr = result.getString("stderr").orEmpty(),
                    exitCode = result.getInt("exitCode", -1),
                    errCode = result.getInt("err", Int.MIN_VALUE),
                    errMsg = result.getString("errmsg"),
                ),
            )
        } catch (e: Throwable) {
            deferred.completeExceptionally(e)
        }
    }

    private fun estimateBytes(bundle: Bundle): Int {
        var total = 0
        for (key in bundle.keySet()) {
            total += key.length
            when (val value = bundle.get(key)) {
                is String -> total += value.length
                is Bundle -> total += estimateBytes(value)
                is Array<*> -> total += value.size * 8
            }
        }
        return total
    }
}
