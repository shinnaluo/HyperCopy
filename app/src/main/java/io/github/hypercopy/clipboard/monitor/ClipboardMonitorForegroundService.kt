package io.github.hypercopy.clipboard.monitor

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.MainActivity

private const val TAG = "HyperCopy"

class ClipboardMonitorForegroundService : Service() {
    private var screenOffPaused = false

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    HyperLog.d(TAG, "screen off, pause shizuku clipboard monitor")
                    pauseForScreenOff()
                }
                Intent.ACTION_SCREEN_ON -> {
                    HyperLog.d(TAG, "screen on, resume shizuku clipboard monitor")
                    resumeAfterScreenOn()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        updateNotification(ShizukuClipboardMonitor.Status.Checking, startForeground = true)
        ContextCompat.registerReceiver(
            this,
            screenReceiver,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (isScreenOff()) {
            // 刚启动就处于息屏状态：先不拉 logcat，等亮屏再开始
            screenOffPaused = true
            updateNotification(ShizukuClipboardMonitor.Status.Stopped)
        } else {
            screenOffPaused = false
            startMonitor()
        }
        // 不再让系统无条件拉起：被杀通常是系统在省电，等用户打开 App 或复制时再恢复
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screenReceiver) }
        ShizukuClipboardMonitor.stop()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun pauseForScreenOff() {
        if (screenOffPaused) return
        screenOffPaused = true
        ShizukuClipboardMonitor.stop()
        updateNotification(ShizukuClipboardMonitor.Status.Stopped)
    }

    private fun resumeAfterScreenOn() {
        if (!screenOffPaused) return
        screenOffPaused = false
        startMonitor()
    }

    private fun startMonitor() {
        ShizukuClipboardMonitor.start(applicationContext) { status -> updateNotification(status) }
    }

    private fun isScreenOff(): Boolean {
        val powerManager = getSystemService(PowerManager::class.java) ?: return false
        return !powerManager.isInteractive
    }

    private fun updateNotification(status: ShizukuClipboardMonitor.Status, startForeground: Boolean = false) {
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val text = if (screenOffPaused && status != ShizukuClipboardMonitor.Status.PermissionDenied &&
            status != ShizukuClipboardMonitor.Status.Unavailable
        ) {
            getString(R.string.notification_foreground_service_paused)
        } else {
            getString(status.textResource())
        }
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.notification_foreground_service_title))
            .setContentText(text)
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()

        if (!startForeground) {
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, notification)
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun ShizukuClipboardMonitor.Status.textResource(): Int = when (this) {
        ShizukuClipboardMonitor.Status.Checking -> R.string.notification_foreground_service_checking
        ShizukuClipboardMonitor.Status.RunningShizuku -> R.string.notification_foreground_service_running_shizuku
        ShizukuClipboardMonitor.Status.RunningReadLogs -> R.string.notification_foreground_service_running_read_logs
        ShizukuClipboardMonitor.Status.PermissionDenied -> R.string.notification_foreground_service_permission_denied
        ShizukuClipboardMonitor.Status.Unavailable -> R.string.notification_foreground_service_unavailable
        ShizukuClipboardMonitor.Status.Stopped -> R.string.notification_foreground_service_stopped
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        // 换了新 id：只有新建渠道才能真的把重要性降到 MIN，旧渠道用户已设置过就不会再变
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notification_channel_foreground_service_name),
            NotificationManager.IMPORTANCE_MIN,
        ).apply {
            description = getString(R.string.notification_channel_foreground_service_description)
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private companion object {
        const val CHANNEL_ID = "clipboard_monitor_service_v2"
        const val NOTIFICATION_ID = 1002
    }
}