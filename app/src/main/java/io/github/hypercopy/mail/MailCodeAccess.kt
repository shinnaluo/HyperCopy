package io.github.hypercopy.mail

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings

/**
 * 邮箱验证码通道的授权入口。
 *
 * 走「通知监听」而不是 IMAP：邮箱验证码邮件到达时，QQ 邮箱等 App 自己会弹一条通知，
 * 通知里就带着「验证码 123456」这一行，读通知比后台轮询收件箱省电得多，也不用让用户
 * 在 App 里存一个邮箱密码（那是不可接受的口令落库）。
 *
 * IMAP 轮询作为兜底留到后面做：只有用户主动关掉了邮件 App 的通知、或者用了不带通知的
 * 客户端时才需要它。
 */
object MailCodeAccess {
    /** 系统设置里「通知使用权」是否已经给了本应用。 */
    fun isGranted(context: Context): Boolean {
        val expected = ComponentName(context, MailCodeNotificationListener::class.java)
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners",
        ) ?: return false
        return enabled.split(':').any { entry ->
            ComponentName.unflattenFromString(entry) == expected
        }
    }

    /** 跳到系统的「通知使用权」列表页，这一页没有可以直接定位到本应用的深链。 */
    fun openSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(intent) }
    }
}