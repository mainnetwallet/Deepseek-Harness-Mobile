package com.dshmobile.app

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

sealed interface TermuxResult {
    data class Finished(val exitCode: Int, val stdout: String, val stderr: String) : TermuxResult
    data class Failed(val reason: Reason, val message: String) : TermuxResult

    enum class Reason { NOT_INSTALLED, PERMISSION_DENIED, NOT_ALLOWED_BY_TERMUX, NO_RESULT, ERROR }
}

/** Sends commands to Termux through the documented RUN_COMMAND intent and reports the real result. */
class TermuxBridge(context: Context) {
    private val context = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())

    fun isInstalled(): Boolean = try {
        @Suppress("DEPRECATION")
        context.packageManager.getPackageInfo(DshConfig.TERMUX_PACKAGE, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    fun hasRunCommandPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, PERMISSION_RUN_COMMAND) ==
            PackageManager.PERMISSION_GRANTED

    /** Result is delivered on the main thread exactly once. */
    fun run(args: List<String>, timeoutMs: Long = DshConfig.TERMUX_RESULT_TIMEOUT_MS, onResult: (TermuxResult) -> Unit) {
        if (!isInstalled()) {
            onResult(TermuxResult.Failed(TermuxResult.Reason.NOT_INSTALLED, "Termux is not installed"))
            return
        }
        val id = nextId.getAndIncrement()
        pending[id] = onResult

        val callback = Intent(context, CommandResultReceiver::class.java).putExtra(EXTRA_EXECUTION_ID, id)
        // Termux fills result extras into this PendingIntent, so it must be mutable (explicit target only).
        val pendingIntent = PendingIntent.getBroadcast(
            context, id, callback,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )

        val intent = Intent().apply {
            setClassName(DshConfig.TERMUX_PACKAGE, "com.termux.app.RunCommandService")
            action = "com.termux.RUN_COMMAND"
            putExtra("com.termux.RUN_COMMAND_PATH", DshConfig.TERMUX_BASH)
            putExtra("com.termux.RUN_COMMAND_ARGUMENTS", args.toTypedArray())
            putExtra("com.termux.RUN_COMMAND_WORKDIR", DshConfig.TERMUX_HOME)
            putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", pendingIntent)
        }

        try {
            val component = context.startForegroundService(intent)
            if (component == null) {
                complete(id, TermuxResult.Failed(TermuxResult.Reason.NOT_ALLOWED_BY_TERMUX, "Termux RunCommandService not reachable"))
                return
            }
        } catch (e: SecurityException) {
            complete(id, TermuxResult.Failed(TermuxResult.Reason.PERMISSION_DENIED, e.message ?: "Permission denied"))
            return
        } catch (e: Exception) {
            complete(id, TermuxResult.Failed(TermuxResult.Reason.ERROR, e.message ?: e.javaClass.simpleName))
            return
        }

        // A non-positive timeout means "no timer": a long-running task reports only when it ends.
        if (timeoutMs > 0) {
            handler.postDelayed({
                complete(id, TermuxResult.Failed(TermuxResult.Reason.NO_RESULT, "Termux did not report a result"))
            }, timeoutMs)
        }
    }

    suspend fun runAwait(args: List<String>, timeoutMs: Long = DshConfig.TERMUX_RESULT_TIMEOUT_MS): TermuxResult =
        suspendCancellableCoroutine { cont -> run(args, timeoutMs) { cont.resume(it) } }

    suspend fun ensureScript(): TermuxResult = runAwait(StartupScript.ensureArgs())

    /**
     * Starts DSH as a long-running Termux task. The start script stays alive while the server runs (that keeps
     * Termux's foreground service, and therefore DSH, from being stopped), so this never waits for it:
     * [onResult] fires on the main thread only when the script ends, which is either an early start failure
     * or, much later, the server stopping.
     */
    fun launchDsh(mode: DshMode, onResult: (TermuxResult) -> Unit) =
        run(StartupScript.startArgs(mode), 0L, onResult)

    /** Latest tokenised DSH URL from the server log, or null (validated by [UrlPolicy.parseAuthUrl]). */
    suspend fun readAuthUrl(): String? {
        val r = runAwait(StartupScript.readAuthUrlArgs(), 8_000L)
        return if (r is TermuxResult.Finished) UrlPolicy.parseAuthUrl(r.stdout) else null
    }

    suspend fun stopDsh(): TermuxResult = runAwait(StartupScript.stopArgs(), 20_000L)

    private fun complete(id: Int, result: TermuxResult) {
        pending.remove(id)?.invoke(result)
    }

    companion object {
        const val PERMISSION_RUN_COMMAND = "com.termux.permission.RUN_COMMAND"
        const val EXTRA_EXECUTION_ID = "dsh_execution_id"

        private val nextId = AtomicInteger(1)
        private val pending = ConcurrentHashMap<Int, (TermuxResult) -> Unit>()

        internal fun deliver(id: Int, bundle: Bundle?) {
            val callback = pending.remove(id) ?: return
            if (bundle == null) {
                callback(TermuxResult.Failed(TermuxResult.Reason.NO_RESULT, "Empty result from Termux"))
                return
            }
            val errMsg = bundle.getString("errmsg").orEmpty()
            val hasExit = bundle.containsKey("exitCode")
            if (!hasExit && errMsg.isNotEmpty()) {
                val reason = if (errMsg.contains("allow-external-apps", ignoreCase = true))
                    TermuxResult.Reason.NOT_ALLOWED_BY_TERMUX else TermuxResult.Reason.ERROR
                callback(TermuxResult.Failed(reason, errMsg))
                return
            }
            callback(
                TermuxResult.Finished(
                    exitCode = if (hasExit) bundle.getInt("exitCode") else -1,
                    stdout = bundle.getString("stdout").orEmpty(),
                    stderr = bundle.getString("stderr").orEmpty(),
                ),
            )
        }
    }
}

/** Receives the result Termux sends back through the PendingIntent. Not exported. */
class CommandResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra(TermuxBridge.EXTRA_EXECUTION_ID, -1)
        TermuxBridge.deliver(id, intent.getBundleExtra("result"))
    }
}
