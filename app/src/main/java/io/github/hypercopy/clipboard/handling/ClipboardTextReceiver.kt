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
        if (SettingsRepository(context.applicationContext).readClipboardMonitorMode() != Config.CLIPBOARD_MONITOR_MODE_LSPOSED) return
        val text = intent.getStringExtra(Config.EXTRA_CLIPBOARD_TEXT) ?: return
        val source = intent.getStringExtra(Config.EXTRA_CLIPBOARD_SOURCE) ?: "unknown"
        // 广播是系统进程发来的前台广播，onReceive 有超时；读盘、跑规则、发通知全部挪到工作线程，
        // 不再阻塞主线程，也避免主线程卡顿触发 ANR。
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        Thread({
            try {
                ClipboardTextHandler.handle(appContext, text, source)
            } catch (throwable: Throwable) {
                HyperLog.d(TAG, "handle clipboard text failed", throwable)
            } finally {
                runCatching { pendingResult.finish() }
            }
        }, "HyperCopy-ClipboardReceiver").start()
    }
}