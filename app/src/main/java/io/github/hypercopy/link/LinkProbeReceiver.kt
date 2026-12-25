package io.github.hypercopy.link

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.hypercopy.Config

/**
 * hook 侧判定的落点。
 *
 * 判定发生在 system_server 里，App 只能被动接收结果；这条广播是唯一能把
 * 「为什么没接管」带回可见界面的通道。发广播的是系统，接收方必须 exported，
 * 没有可用的签名权限挡（模块自己也发不出系统级广播），所以这里只做最小校验：
 * 动作对得上、结论非空就记，别的一概不认。
 */
class LinkProbeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Config.ACTION_LINK_PROBE) return
        val verdict = intent.getStringExtra(Config.EXTRA_LINK_PROBE_VERDICT).orEmpty()
        if (verdict.isBlank()) return
        runCatching {
            LinkInterceptProbe.recordAttempt(
                context,
                LinkInterceptProbe.Attempt(
                    at = System.currentTimeMillis(),
                    verdict = verdict,
                    source = intent.getStringExtra(Config.EXTRA_LINK_PROBE_CALLER).orEmpty(),
                    target = intent.getStringExtra(Config.EXTRA_LINK_PROBE_TARGET).orEmpty(),
                    host = intent.getStringExtra(Config.EXTRA_LINK_PROBE_HOST).orEmpty(),
                    keys = intent.getStringExtra(Config.EXTRA_LINK_PROBE_KEYS).orEmpty(),
                ),
            )
        }
    }
}
