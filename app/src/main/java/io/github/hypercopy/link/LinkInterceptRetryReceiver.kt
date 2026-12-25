package io.github.hypercopy.link

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.hypercopy.Config
import io.github.hypercopy.clipboard.handling.LinkInterceptActivity

/**
 * 改道兜底：hook 从 system_server 起透明页被拒时，改由本应用进程起。
 *
 * 为什么需要两条通道：`startActivity` 的拒绝理由分「身份」与「组件」两类，系统进程
 * （uid 1000）和本应用进程在这两类上的待遇并不一样——真机上系统进程拿到的
 * `SecurityException` 在应用进程里未必出现。两条都试一遍，诊断页才能显示到底卡在哪边。
 *
 * 这里只做一件事：把透明页拉起来。起不来就记一条失败（带异常名），
 * 让用户看到的仍然是「接管失败」而不是「点了没反应」。
 */
class LinkInterceptRetryReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Config.ACTION_LINK_INTERCEPT_RETRY) return
        val url = intent.getStringExtra(Config.EXTRA_LINK_INTERCEPT_URL).orEmpty()
        val caller = intent.getStringExtra(Config.EXTRA_LINK_INTERCEPT_CALLER).orEmpty()
        if (url.isBlank()) return
        try {
            context.startActivity(
                Intent(context, LinkInterceptActivity::class.java)
                    .putExtra(Config.EXTRA_LINK_INTERCEPT_URL, url)
                    .putExtra(Config.EXTRA_LINK_INTERCEPT_CALLER, caller)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        } catch (throwable: Throwable) {
            runCatching {
                LinkInterceptProbe.recordAttempt(
                    context,
                    LinkInterceptProbe.Attempt(
                        at = System.currentTimeMillis(),
                        verdict = LinkProbeVerdict.LAUNCH_FAILED,
                        source = caller,
                        target = "",
                        host = LinkInterceptProbe.hostOf(url),
                        keys = describe(throwable),
                    ),
                )
            }
        }
    }

    /** 异常名 + 消息：`SecurityException: Permission Denial: ...` 才是能定位的那半句。 */
    private fun describe(throwable: Throwable): String {
        val message = throwable.message.orEmpty()
        val text = throwable.javaClass.simpleName + if (message.isEmpty()) "" else ": " + message
        return if (text.length > 160) text.take(159) + "…" else text
    }
}
