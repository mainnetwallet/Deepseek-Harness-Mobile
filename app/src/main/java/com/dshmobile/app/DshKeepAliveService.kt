package com.dshmobile.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Foreground service that shows a persistent notification, holds a bounded partial
 * WakeLock and checks the local DSH server every 15 s. It never guarantees uninterrupted
 * background execution; Android or the OEM may still stop it.
 */
class DshKeepAliveService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var loopJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private val policy = RecoveryPolicy()
    private lateinit var repo: SettingsRepository
    private lateinit var bridge: TermuxBridge
    private var lastStatus: Int = R.string.notif_status_checking

    override fun onCreate() {
        super.onCreate()
        repo = SettingsRepository(applicationContext)
        bridge = TermuxBridge(applicationContext)
        createChannel()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            handleStop()
            return START_NOT_STICKY
        }
        if (!enterForeground()) {
            stopSelf()
            return START_NOT_STICKY
        }
        policy.reset()
        startLoop()
        return START_NOT_STICKY
    }

    private fun enterForeground(): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(lastStatus), type)
        true
    } catch (e: Exception) {
        // Android refused the foreground start (for example a background-start restriction).
        false
    }

    private fun startLoop() {
        if (loopJob?.isActive == true) return
        loopJob = scope.launch {
            while (isActive) {
                val settings = repo.current()
                if (settings.userStopped || !settings.keepAlive) {
                    shutdown()
                    return@launch
                }
                renewWakeLock()
                if (ServerProbe.isUpAsync()) {
                    policy.onServerUp()
                    updateStatus(R.string.notif_status_running)
                } else {
                    when (policy.onServerDown()) {
                        RecoveryPolicy.Decision.RECOVER -> {
                            updateStatus(R.string.notif_status_recovering)
                            // The script refuses to start a second process if one is already starting or running.
                            bridge.run(StartupScript.ensureArgs()) {
                                bridge.run(StartupScript.startArgs(settings.mode)) { }
                            }
                        }
                        RecoveryPolicy.Decision.GIVE_UP -> updateStatus(R.string.notif_status_failed)
                        RecoveryPolicy.Decision.WAIT -> Unit
                    }
                }
                delay(DshConfig.SERVICE_CHECK_INTERVAL_MS)
            }
        }
    }

    private fun handleStop() {
        scope.launch {
            repo.setUserStopped(true)
            bridge.run(StartupScript.stopArgs(), 20_000L) { }
            shutdown()
        }
    }

    private fun shutdown() {
        loopJob?.cancel()
        releaseWakeLock()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun renewWakeLock() {
        val lock = wakeLock ?: (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DshMobile:KeepAlive")
            .apply { setReferenceCounted(false) }
            .also { wakeLock = it }
        // Bounded: expires on its own if this loop ever stops renewing it.
        lock.acquire(WAKELOCK_TIMEOUT_MS)
    }

    private fun releaseWakeLock() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private fun updateStatus(status: Int) {
        if (status == lastStatus) return
        lastStatus = status
        getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(status))
    }

    private fun createChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID, getString(R.string.notif_channel_name), NotificationManager.IMPORTANCE_LOW,
        ).apply { description = getString(R.string.notif_channel_desc) }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(status: Int): Notification {
        val openIntent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val open = PendingIntent.getActivity(this, 1, openIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val stopIntent = Intent(this, DshKeepAliveService::class.java).setAction(ACTION_STOP)
        val stop = PendingIntent.getService(this, 2, stopIntent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_dsh)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(status))
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(R.string.action_open), open)
            .addAction(0, getString(R.string.action_stop), stop)
            .build()
    }

    override fun onDestroy() {
        releaseWakeLock()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_STOP = "com.dshmobile.app.action.STOP"
        private const val CHANNEL_ID = "dsh_keepalive"
        private const val NOTIFICATION_ID = 3080
        private const val WAKELOCK_TIMEOUT_MS = 2 * 60 * 1000L

        fun start(context: Context) {
            context.startForegroundService(Intent(context, DshKeepAliveService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DshKeepAliveService::class.java))
        }
    }
}
