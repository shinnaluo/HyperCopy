package io.github.hypercopy.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.hypercopy.Config
import io.github.hypercopy.data.settings.SettingsRepository

/**
 * 通知上的「填入」按钮。
 *
 * 点击时用户通常正停在目标 App 的验证码输入框上，这时注入按键才打得准。
 * 先补一次剪贴板（通知挂了几分钟，中间可能复制过别的东西），再注入。
 *
 * 这次注入带 `manual = true`：用户已经明确点了按钮，就不该再被「停在短信界面不填」
 * 和「排除名单不填」这两条自动策略拦住——它们要防的是自动行为，不是一次点击。
 */
class SmsCodeFillReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Config.ACTION_SMS_CODE_FILL) return
        val code = intent.getStringExtra(Config.EXTRA_SMS_CODE).orEmpty()
        if (code.isBlank()) return
        val pending = goAsync()
        Thread {
            try {
                val settings = SettingsRepository(context)
                if (settings.readSmsCodeClipboard()) PrivilegedClipboard.write(context, code)
                val injected = PrivilegedClipboard.requestInject(
                    context,
                    code,
                    settings.readSmsCodeFillDelay(),
                    manual = true,
                )
                if (injected) {
                    SmsCodeNotifier.cancel(context)
                    SmsCodeRecordStore.markFilled(context, code)
                }
            } finally {
                pending.finish()
            }
        }.start()
    }
}