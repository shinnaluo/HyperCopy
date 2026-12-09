package io.github.hypercopy.clipboard.handling

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.settings.SettingsRepository

private const val TAG = "HyperCopy"

class ClipboardTextReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Config.ACTION_HANDLE_CLIPBOARD_TEXT) return
        val text = intent.getStringExtra(Config.EXTRA_CLIPBOARD_TEXT) ?: return
        val source = intent.getStringExtra(Config.EXTRA_CLIPBOARD_SOURCE) ?: "unknown"
        // 广播是系统进程发来的前台广播，onReceive 有超时；读盘、判监听模式、跑规则、发通知全部挪到工作线程，
        // 主线程只做取 extra 这类纯内存操作，冷启动时不占主线程时间。
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        Thread({
            try {
                val mode = SettingsRepository(appContext).readClipboardMonitorMode()
                if (mode == Config.CLIPBOARD_MONITOR_MODE_LSPOSED) {
                    ClipboardTextHandler.handle(appContext, text, source)
                } else {
                    HyperLog.d(TAG, "clipboard broadcast ignored, monitor mode=$mode")
                }
            } catch (throwable: Throwable) {
                HyperLog.d(TAG, "handle clipboard text failed", throwable)
            } finally {
                runCatching { pendingResult.finish() }
            }
        }, "HyperCopy-ClipboardReceiver").start()
    }
}