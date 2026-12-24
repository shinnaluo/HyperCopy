package io.github.hypercopy.startup

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.hypercopy.HyperLog
import io.github.hypercopy.mail.MailCodePoller

/**
 * 开机 / 覆盖安装之后，把后台活儿重新接上。
 *
 * 以前整个项目没有任何自启入口：开机后进程要等系统绑定通知监听、或用户点开 App 才起来，
 * 于是「重启后 IMAP 轮询什么时候恢复」取决于哪个入口先来，有时干脆一直不恢复。
 * 这里只做重排，和 [io.github.hypercopy.App.onCreate] 里的调用等价。
 *
 * 剪贴板监听不在这里：它跑在 system_server 的 hook 里，随系统进程起，与 App 进程无关。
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
    }

    private companion object {
        const val TAG = "BootReceiver"
    }
}
