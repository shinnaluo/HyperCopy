package io.github.hypercopy.sms

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.privileged.MiuiXmsfNetworkBlocker
import io.github.hypercopy.data.settings.SettingsRepository

/**
 * 没填进去时弹一条通知：验证码放在标题里，动作是「填入」。
 *
 * 通知只是提示，不承担复制职责——复制在 [SmsCodeDispatcher] 里已经做完了。
 * 已经自动填进输入框的短信不弹这条：用户能直接在输入框里看到码，多一条横幅只会
 * 跟着短信应用那条一起把输入框挡住。
 *
 * 没开「写入剪贴板」时（[island]），这条通知会额外挂上小米超级岛的焦点通知参数：
 * 岛展开就是验证码，右侧按钮负责复制——这就是不开剪贴板时的替代路径。
 */
object SmsCodeNotifier {
    const val NOTIFICATION_ID = 1201
    private const val CHANNEL_ID = "hypercopy_sms_code"
    private const val TAG = "HyperCopy"

    /** @param company 短信签名（`【淘宝】` 里的「淘宝」），有就优先显示它，比 1069 开头的号码好认。 */
    fun show(
        context: Context,
        code: String,
        sender: String,
        company: String = "",
        notifyMinutes: Int = Config.DEFAULT_SMS_CODE_NOTIFY_MINUTES,
        island: Boolean = false,
    ) {
        ensureChannel(context)
        val source = company.ifBlank { sender }
        val text = if (source.isNotBlank()) {
            context.getString(R.string.sms_code_notification_text_from, source)
        } else {
            context.getString(R.string.sms_code_notification_text)
        }
        val title = context.getString(R.string.sms_code_notification_title, code)
        val fillIntent = Intent(context, SmsCodeFillReceiver::class.java)
            .setAction(Config.ACTION_SMS_CODE_FILL)
            .putExtra(Config.EXTRA_SMS_CODE, code)
        val fillPendingIntent = PendingIntent.getBroadcast(
            context,
            code.hashCode(),
            fillIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // 点通知本体只复制、不键入：这时用户可能停在任何页面，打字会落错地方
        val copyIntent = Intent(context, SmsCodeFillReceiver::class.java)
            .setAction(Config.ACTION_SMS_CODE_FILL)
            .putExtra(Config.EXTRA_SMS_CODE, code)
            .putExtra(Config.EXTRA_SMS_CODE_COPY_ONLY, true)
        val copyPendingIntent = PendingIntent.getBroadcast(
            context,
            code.hashCode() xor 0x5f,
            copyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_upload)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(copyPendingIntent)
            .setAutoCancel(true)
            // 0 表示一直留着，直到用户点掉或被下一条替换
            .apply {
                if (notifyMinutes > 0) setTimeoutAfter(notifyMinutes * 60_000L)
            }
            // 没填进去才需要用户点一下，这时横幅和动作都有意义
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .addAction(
                android.R.drawable.ic_menu_edit,
                context.getString(R.string.sms_code_action_fill),
                fillPendingIntent,
            )
        runCatching {
            val notification = builder.build()
            if (island) {
                SmsCodeIslandNotification.apply(
                    context = context,
                    notification = notification,
                    code = code,
                    source = source.ifBlank { context.getString(R.string.sms_code_island_source) },
                    hint = context.getString(R.string.sms_code_island_hint),
                    copyActionTitle = context.getString(R.string.sms_code_action_copy),
                    copyPendingIntent = copyPendingIntent,
                )
            }
            val manager = NotificationManagerCompat.from(context)
            val post = { manager.notify(NOTIFICATION_ID, notification) }
            // 小米会把第三方应用的焦点通知拦掉，开关打开时先临时断开 xmsf 网络；
            // 没给 Shizuku 授权会自己退回直接发送，不会卡住。
            if (island && SettingsRepository(context).readMiuiIslandBypassRestriction()) {
                MiuiXmsfNetworkBlocker.notifyWithTemporaryBlock(context, post)
            } else {
                post()
            }
        }.onFailure { HyperLog.d(TAG, "post sms code notification failed", it) }
    }

    fun cancel(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }

    private fun ensureChannel(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.sms_code_channel_name),
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = context.getString(R.string.sms_code_channel_description)
        }
        runCatching { manager.createNotificationChannel(channel) }
    }
}