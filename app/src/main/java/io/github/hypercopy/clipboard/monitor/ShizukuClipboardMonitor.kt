package io.github.hypercopy.clipboard.monitor

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.core.content.ContextCompat
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.events.EventLogRepository

object ShizukuClipboardMonitor {
    private const val TAG = "HyperCopy"

    /** 连续重建上限：超过就放弃，避免在没权限时无限重启。 */
    private const val MAX_RESTART_ATTEMPTS = 3

    /** 跑够这么久才算「稳定」，之后计数清零；秒退会被当成失败继续退避。 */
    private const val STABLE_RUNNING_MILLIS = 30_000L
    private val RESTART_DELAYS_MILLIS = longArrayOf(2_000L, 6_000L, 15_000L)

    private var detector: ShizukuLogcatClipboardDetector? = null
    private var probe: ClipboardChangeProbe? = null
    private var startGeneration = 0
    private var restartAttempts = 0
    private var runningSince = 0L
    private val restartHandler = Handler(Looper.getMainLooper())
    @Volatile
    private var currentStatus = Status.Stopped

    enum class Status {
        Checking,
        RunningShizuku,
        RunningReadLogs,
        PermissionDenied,
        Unavailable,
        Stopped,
    }

    fun start(context: Context, onStatusChanged: (Status) -> Unit = {}) {
        val appContext = context.applicationContext
        if (detector != null) {
            onStatusChanged(currentStatus)
            return
        }
        val generation = ++startGeneration
        restartAttempts = 0
        runningSince = 0L
        updateStatus(Status.Checking, onStatusChanged)
        startProbe(appContext)
        ShizukuPermission.waitForAvailable { available ->
            if (generation != startGeneration) return@waitForAvailable
            if (available) {
                startWithShizuku(appContext, generation, onStatusChanged)
            } else {
                startWithReadLogsFallback(appContext, generation, onStatusChanged)
            }
        }
    }

    private fun startWithShizuku(appContext: Context, generation: Int, onStatusChanged: (Status) -> Unit) {
        if (detector != null) return
        ShizukuPermission.requestIfNeeded { granted ->
            if (generation != startGeneration) return@requestIfNeeded
            if (granted) {
                startDetector(appContext, generation, Status.RunningShizuku, onStatusChanged) { command -> ShizukuProcess.start(command) }
            } else {
                updateStatus(Status.PermissionDenied, onStatusChanged)
                Toast.makeText(appContext, R.string.toast_shizuku_permission_denied, Toast.LENGTH_SHORT).show()
                HyperLog.d(TAG, "Shizuku permission denied")
                runCatching {
                    EventLogRepository.record(
                        appContext,
                        EventKind.PermissionLost,
                        appContext.getString(R.string.event_detail_permission_lost),
                    )
                }
            }
        }
    }

    private fun startWithReadLogsFallback(appContext: Context, generation: Int, onStatusChanged: (Status) -> Unit) {
        if (detector != null) return
        if (hasReadLogsPermission(appContext)) {
            startDetector(appContext, generation, Status.RunningReadLogs, onStatusChanged) { command -> Runtime.getRuntime().exec(command) }
        } else {
            updateStatus(Status.Unavailable, onStatusChanged)
            Toast.makeText(appContext, R.string.toast_shizuku_unavailable, Toast.LENGTH_SHORT).show()
            HyperLog.d(TAG, "Shizuku unavailable and READ_LOGS not granted")
        }
    }

    fun stop() {
        startGeneration++
        detector?.stop()
        detector = null
        probe?.stop()
        probe = null
        currentStatus = Status.Stopped
        HyperLog.d(TAG, "stop Shizuku clipboard monitor")
    }

    private fun startProbe(context: Context) {
        if (probe != null) return
        probe = ClipboardChangeProbe(context).also { it.start() }
    }

    private fun startDetector(
        context: Context,
        generation: Int,
        runningStatus: Status,
        onStatusChanged: (Status) -> Unit,
        processStarter: (Array<String>) -> Process?,
    ) {
        if (detector != null) return
        val appContext = context.applicationContext
        detector = ShizukuLogcatClipboardDetector(
            packageName = context.packageName,
            processStarter = processStarter,
            onRunningChanged = { running ->
                if (generation == startGeneration) {
                    if (running) {
                        runningSince = System.currentTimeMillis()
                        updateStatus(runningStatus, onStatusChanged)
                        if (restartAttempts > 0) {
                            runCatching {
                                EventLogRepository.record(
                                    appContext,
                                    EventKind.MonitorRestarted,
                                    appContext.getString(R.string.event_detail_monitor_restarted, restartAttempts),
                                )
                            }
                        }
                    } else {
                        val lasted = if (runningSince > 0L) System.currentTimeMillis() - runningSince else 0L
                        runningSince = 0L
                        if (lasted >= STABLE_RUNNING_MILLIS) restartAttempts = 0
                        updateStatus(Status.Stopped, onStatusChanged)
                        scheduleRestart(appContext, generation, runningStatus, onStatusChanged, processStarter)
                    }
                }
            },
        ) {
            ClipboardFocusRequester.request(context)
        }.also { it.start() }
    }

    /**
     * logcat 子进程被系统回收时自动重建：2s / 6s / 15s 三次退避。
     * 连续三次都活不过 30 秒就放弃，标记不可用并留一条活动记录。
     */
    private fun scheduleRestart(
        context: Context,
        generation: Int,
        runningStatus: Status,
        onStatusChanged: (Status) -> Unit,
        processStarter: (Array<String>) -> Process?,
    ) {
        detector = null
        if (restartAttempts >= MAX_RESTART_ATTEMPTS) {
            restartAttempts = 0
            updateStatus(Status.Unavailable, onStatusChanged)
            runCatching {
                EventLogRepository.record(
                    context,
                    EventKind.MonitorStopped,
                    context.getString(R.string.event_detail_monitor_stopped, MAX_RESTART_ATTEMPTS),
                )
            }
            return
        }
        val attempt = ++restartAttempts
        val delay = RESTART_DELAYS_MILLIS[minOf(attempt - 1, RESTART_DELAYS_MILLIS.lastIndex)]
        HyperLog.d(TAG, "logcat detector stopped, restart #$attempt in ${delay}ms")
        restartHandler.postDelayed(
            {
                if (generation != startGeneration) return@postDelayed
                if (detector != null) return@postDelayed
                startDetector(context, generation, runningStatus, onStatusChanged, processStarter)
            },
            delay,
        )
    }

    private fun updateStatus(status: Status, onStatusChanged: (Status) -> Unit) {
        currentStatus = status
        onStatusChanged(status)
    }

    private fun hasReadLogsPermission(context: Context): Boolean {
        return ContextCompat.checkSelfPermission(context, Manifest.permission.READ_LOGS) == PackageManager.PERMISSION_GRANTED
    }
}
