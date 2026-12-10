package io.github.hypercopy.mail

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.github.hypercopy.HyperLog
import io.github.hypercopy.sms.SmsCodeDispatcher

/**
 * 从邮箱 App 的通知里捡验证码。
 *
 * 只认通知正文里的文字，不碰收件箱、不存任何邮箱账号。拿到正文后直接交给短信那条
 * [SmsCodeDispatcher]，提取、去重、写剪贴板、超级岛、自动填入全部复用同一套逻辑，
 * 于是「短信验证码」和「邮箱验证码」在用户眼里就是同一个功能，只是来源不同。
 *
 * 电量上只多一个空转的监听回调：系统有通知才回调，没通知就完全不耗电，这也是选通知
 * 监听而不是 IMAP 轮询的原因。
 */
class MailCodeNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val posted = sbn ?: return
        val label = MAIL_PACKAGES[posted.packageName] ?: return
        val notification = posted.notification ?: return
        // 同一封邮件的「摘要」那条没有正文，处理了只会多记一条空的
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras = notification.extras ?: return
        val pieces = buildList {
            extras.getCharSequence(Notification.EXTRA_TITLE)?.let { add(it.toString()) }
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.let { add(it.toString()) }
            extras.getCharSequence(Notification.EXTRA_TEXT)?.let { add(it.toString()) }
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { add(it.toString()) }
        }
        val body = pieces.joinToString(" ").trim()
        // 没有任何数字就不用往下走了，验证码必然是数字
        if (body.isEmpty() || body.none { it.isDigit() }) return

        HyperLog.d(TAG, "mail notification from $label, len=${body.length}")
        SmsCodeDispatcher.dispatch(this, body, label)
    }

    private companion object {
        const val TAG = "HyperCopy"

        /** 只监听会推送验证码的邮箱客户端，包名写死而不扫描全部应用，省电也省心。 */
        val MAIL_PACKAGES = mapOf(
            "com.tencent.androidqqmail" to "QQ邮箱",
            "com.netease.mail" to "网易邮箱",
            "com.google.android.gm" to "Gmail",
            "com.microsoft.office.outlook" to "Outlook",
        )
    }
}