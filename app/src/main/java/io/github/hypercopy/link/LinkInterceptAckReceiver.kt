package io.github.hypercopy.link

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.hypercopy.Config

/**
 * hook 应用完配置后的回执落点。
 *
 * 和 [LinkProbeReceiver] 一样必须导出：发广播的是 `system_server`，系统进程不持本应用的自定义权限，
 * 签名级权限挡不住伪造、也挡不住它。所以入口处只做最小校验——动作对得上就记，
 * 而且记的只是三个数字与时间戳，伪造最多让诊断页显示一行假回执，不能触发任何动作。
 */
class LinkInterceptAckReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Config.ACTION_LINK_INTERCEPT_ACK) return
        runCatching {
            LinkInterceptAck.record(
                context = context,
                enabled = intent.getBooleanExtra(Config.EXTRA_LINK_ACK_ENABLED, false),
                packages = intent.getIntExtra(Config.EXTRA_LINK_ACK_PACKAGES, 0),
                exclusions = intent.getIntExtra(Config.EXTRA_LINK_ACK_EXCLUSIONS, 0),
            )
        }
    }
}
