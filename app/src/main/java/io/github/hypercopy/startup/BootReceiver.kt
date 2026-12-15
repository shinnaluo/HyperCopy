package io.github.hypercopy.startup

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.clipboard.monitor.ClipboardMonitorController
import io.github.hypercopy.clipboard.monitor.ShizukuPermission
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.mail.MailCodePoller

/**
 * 开机 / 覆盖安装之后，把两件后台活儿重新接上。
 *
 * 以前整个项目没有任何自启入口：开机后进程要等系统绑定通知监听、或用户点开 App 才起来，
 * 于是「重启后 IMAP 轮询和 Shizuku 剪贴板监控什么时候恢复」取决于哪个入口先来，
 * 有时干脆一直不恢复。这里只做重排，两件事都和 [io.github.hypercopy.App.onCreate] 里的调用等价。
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> Unit
            else -> return
        }
        val app = context.applicationContext
        // 开关关着、账号没配齐时 schedule 自己会撤闹钟，这里不用先判断
        runCatching { MailCodePoller.schedule(app) }
            .onFailure { HyperLog.d(TAG, "reschedule mail poll failed", it) }
        // 只在「Shizuku 模式 + 权限还在」时拉前台服务：Shizuku 自己没起来时拉它只会立刻退出，
        // 还会在通知栏闪一下，不如等用户启动 Shizuku 后进 App 再接上
        val shizukuMode = SettingsRepository(app).readClipboardMonitorMode() ==
            Config.CLIPBOARD_MONITOR_MODE_SHIZUKU
        if (shizukuMode && runCatching { ShizukuPermission.isGranted() }.getOrDefault(false)) {
            runCatching { ClipboardMonitorController.startForCurrentMode(app) }
                .onFailure { HyperLog.d(TAG, "restart clipboard monitor failed", it) }
        }
    }

    private companion object {
        const val TAG = "BootReceiver"
    }
}
