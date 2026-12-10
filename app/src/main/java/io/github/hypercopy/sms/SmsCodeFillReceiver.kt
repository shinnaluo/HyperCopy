package io.github.hypercopy.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.hypercopy.Config

/**
 * 通知上的「填入」按钮。
 *
 * 点击时用户通常正停在目标 App 的验证码输入框上，这时注入按键才打得准。
 * 先补一次剪贴板（通知挂了几分钟，中间可能复制过别的东西），再注入。
 */
class SmsCodeFillReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Config.ACTION_SMS_CODE_FILL) return
        val code = intent.getStringExtra(Config.EXTRA_SMS_CODE).orEmpty()
        if (code.isBlank()) return
        val pending = goAsync()
        Thread {
            try {
                PrivilegedClipboard.write(context, code)
                val injected = PrivilegedClipboard.requestInject(context, code)
                if (injected) SmsCodeNotifier.cancel(context)
            } finally {
                pending.finish()
            }
        }.start()
    }
}