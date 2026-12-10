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

/**
 * 提取成功后弹一条通知：验证码放在标题里，动作是「填入」。
 *
 * 通知只是提示，不承担复制职责——复制在 [SmsCodeDispatcher] 里已经做完了，
 * 这里点「填入」才真正往当前输入框敲字。
 *
 * 分两条渠道：已经自动填进去的走低优先级渠道，只在通知栏留一条记录、不弹横幅。
 * 短信应用自己那条通知肯定会弹，本模块再叠一条横幅只会把输入框整个挡住，
 * 用户反而看不到「已经填好了」这件事。Android 8 以后优先级归渠道管，
 * 通知本身压不下来，所以必须是两个渠道。
 */
object SmsCodeNotifier {
    const val NOTIFICATION_ID = 1201
    private const val CHANNEL_ID = "hypercopy_sms_code"
    private const val CHANNEL_ID_SILENT = "hypercopy_sms_code_silent"
    private const val TIMEOUT_MILLIS = 5 * 60 * 1000L
    private const val TAG = "HyperCopy"

    /** @param filled 验证码是否已经自动键入当前输入框；是则不再弹横幅，也不再给「填入」按钮 */
    fun show(context: Context, code: String, sender: String, filled: Boolean) {
        ensureChannel(context, filled)
        val text = when {
            filled && sender.isNotBlank() -> context.getString(R.string.sms_code_notification_text_filled_from, sender)
            filled -> context.getString(R.string.sms_code_notification_text_filled)
            sender.isNotBlank() -> context.getString(R.string.sms_code_notification_text_from, sender)
            else -> context.getString(R.string.sms_code_notification_text)
        }
        val title = if (filled) {
            context.getString(R.string.sms_code_notification_title_filled, code)
        } else {
            context.getString(R.string.sms_code_notification_title, code)
        }
        val builder = NotificationCompat.Builder(context, if (filled) CHANNEL_ID_SILENT else CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_upload)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(TIMEOUT_MILLIS)
        if (filled) {
            builder.setPriority(NotificationCompat.PRIORITY_LOW)
                .setSilent(true)
        } else {
            // 没填进去才需要用户点一下，这时横幅和动作都有意义
            val fillIntent = Intent(context, SmsCodeFillReceiver::class.java)
                .setAction(Config.ACTION_SMS_CODE_FILL)
                .putExtra(Config.EXTRA_SMS_CODE, code)
            val fillPendingIntent = PendingIntent.getBroadcast(
                context,
                code.hashCode(),
                fillIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_MESSAGE)
                .addAction(
                    android.R.drawable.ic_menu_edit,
                    context.getString(R.string.sms_code_action_fill),
                    fillPendingIntent,
                )
        }
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        }.onFailure { HyperLog.d(TAG, "post sms code notification failed", it) }
    }

    fun cancel(context: Context) {
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }

    private fun ensureChannel(context: Context, filled: Boolean) {
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channelId = if (filled) CHANNEL_ID_SILENT else CHANNEL_ID
        if (manager.getNotificationChannel(channelId) != null) return
        val channel = if (filled) {
            NotificationChannel(
                CHANNEL_ID_SILENT,
                context.getString(R.string.sms_code_channel_silent_name),
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = context.getString(R.string.sms_code_channel_silent_description)
                setShowBadge(false)
            }
        } else {
            NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.sms_code_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = context.getString(R.string.sms_code_channel_description)
            }
        }
        runCatching { manager.createNotificationChannel(channel) }
    }
}