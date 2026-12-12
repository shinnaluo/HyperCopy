package io.github.hypercopy.mail

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.settings.SettingsRepository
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
 *
 * 它还兼任 IMAP 兜底通道的两个开关点：连上时排一次闹钟（重启后闹钟会丢，这是唯一
 * 可靠的重排时机），息屏亮起时补查一次。
 */
class MailCodeNotificationListener : NotificationListenerService() {
    private var screenReceiver: BroadcastReceiver? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        // 开机后系统会把这个服务绑起来，闹钟跟着重排；用户关掉通知使用权就只剩 App 自己启动时再排
        MailCodePoller.schedule(this)
        registerScreenReceiver()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        unregisterScreenReceiver()
    }

    override fun onDestroy() {
        unregisterScreenReceiver()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val posted = sbn ?: return
        val label = MAIL_PACKAGES[posted.packageName] ?: return
        // 功能总开关关着就尽早返回：下面每一步都要拼字符串，没必要白算
        if (!SettingsRepository(this).readMailCodeEnabled()) return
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
        SmsCodeDispatcher.dispatchMail(this, body, label)
    }

    /**
     * 亮屏补查。
     *
     * `ACTION_SCREEN_ON` 不能写在 manifest 里（系统不向静态注册者广播），只能趁服务活着时
     * 动态注册。服务被系统绑着的时候基本等于「进程在」，所以这条路在正常场景下一直有效。
     */
    private fun registerScreenReceiver() {
        if (screenReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent?) {
                MailCodePoller.requestPoll(context)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(receiver, filter)
            }
            screenReceiver = receiver
        }.onFailure { HyperLog.d(TAG, "register screen receiver failed", it) }
    }

    private fun unregisterScreenReceiver() {
        val receiver = screenReceiver ?: return
        runCatching { unregisterReceiver(receiver) }
        screenReceiver = null
    }

    private companion object {
        const val TAG = "HyperCopy"

        /** 只监听会推送验证码的邮箱客户端，包名写死而不扫描全部应用，省电也省心。 */
        val MAIL_PACKAGES = mapOf(
            MailCodeAccess.QQ_MAIL_PACKAGE to "QQ邮箱",
            "com.netease.mail" to "网易邮箱",
            "com.google.android.gm" to "Gmail",
            "com.microsoft.office.outlook" to "Outlook",
        )
    }
}