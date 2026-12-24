package io.github.hypercopy.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import io.github.hypercopy.Config
import io.github.hypercopy.data.AppIoScope
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.data.settings.SettingsRepository
import kotlinx.coroutines.launch

/**
 * 通知上的动作入口，两条路：
 *
 * - 点「填入」按钮：补一次剪贴板，再往当前焦点键入。用户这时通常正停在目标 App 的验证码
 *   输入框上，注入才打得准。
 * - 点通知本体：只复制，不键入。停在别的页面时打字会落到不该打的地方。
 *
 * 两条路都带 `manual = true`：用户已经明确点了，就不该再被「停在短信界面不填」和
 * 「排除名单不填」这两条自动策略拦住——它们要防的是自动行为，不是一次点击。
 *
 * 手动触发也不等延迟：延迟是给「刚打开页面、输入框还没出现」的自动场景留的，
 * 用户点完按钮再等两秒，只会以为没反应。
 */
class SmsCodeFillReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Config.ACTION_SMS_CODE_FILL) return
        val code = intent.getStringExtra(Config.EXTRA_SMS_CODE).orEmpty()
        if (code.isBlank()) return
        val copyOnly = intent.getBooleanExtra(Config.EXTRA_SMS_CODE_COPY_ONLY, false)
        val pending = goAsync()
        // 走 AppIoScope：以前每点一次通知按钮就 new 一个线程。这条是「用户点完在等结果」的
        // 路径，建线程的时间也摊在等待里；同样的活儿全 App 其它地方都在 AppIoScope 上跑。
        AppIoScope.launch {
            try {
                if (copyOnly) {
                    // 写不进去就别撤通知：以前这里不看返回值，特权通道没连上（没开 Shizuku/root、
                    // appops 拦了后台写）时通知照样消失，剪贴板里却是空的——用户手里那条码就没了。
                    val copied = PrivilegedClipboard.write(context, code)
                    if (copied) {
                        SmsCodeNotifier.cancelAfterFill(context, code)
                    } else {
                        HyperLog.d(HyperLog.TAG, "copy from notification failed, keep it")
                        toast(context, context.getString(R.string.clipboard_copy_failed))
                    }
                    return@launch
                }
                val settings = SettingsRepository(context)
                if (settings.readSmsCodeClipboard()) PrivilegedClipboard.write(context, code)
                val outcome = PrivilegedClipboard.requestInject(
                    context,
                    code,
                    manual = true,
                    // 手动触发也照用用户调好的间隔与提交设置：他调的就是「我想要的样子」
                    charDelay = settings.readSmsCodeCharDelay(),
                    submit = settings.readSmsCodeAutoSubmit(),
                )
                SmsCodeFillProbe.record(context, outcome.reason)
                if (outcome.accepted) {
                    SmsCodeNotifier.cancelAfterFill(context, code)
                } else {
                    // 注入没交出去（当时没有可打的输入框 / system_server 没回话）：
                    // 别静默，通知留着让用户重试，同时补一次剪贴板给个兜底
                    val copied = PrivilegedClipboard.write(context, code)
                    if (!copied) HyperLog.d(HyperLog.TAG, "fill fallback copy failed")
                    toast(
                        context,
                        context.getString(
                            if (copied) R.string.sms_code_fill_failed_copied else R.string.sms_code_fill_failed,
                        ),
                    )
                }
            } finally {
                pending.finish()
            }
        }
    }

    /** 广播回调在子线程，Toast 得回主线程弹。 */
    private fun toast(context: Context, text: String) {
        Handler(Looper.getMainLooper()).post {
            runCatching { context.toast(text) }
        }
    }
}