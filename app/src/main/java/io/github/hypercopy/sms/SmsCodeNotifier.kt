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
 */
object SmsCodeNotifier {
    const val NOTIFICATION_ID = 1201
    private const val CHANNEL_ID = "hypercopy_sms_code"
    private const val TIMEOUT_MILLIS = 5 * 60 * 1000L
    private const val TAG = "HyperCopy"

    fun show(context: Context, code: String, sender: String) {
        ensureChannel(context)
        val fillIntent = Intent(context, SmsCodeFillReceiver::class.java)
            .setAction(Config.ACTION_SMS_CODE_FILL)
            .putExtra(Config.EXTRA_SMS_CODE, code)
        val fillPendingIntent = PendingIntent.getBroadcast(
            context,
            code.hashCode(),
            fillIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = if (sender.isBlank()) {
            context.getString(R.string.sms_code_notification_text)
        } else {
            context.getString(R.string.sms_code_notification_text_from, sender)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_upload)
            .setContentTitle(context.getString(R.string.sms_code_notification_title, code))
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(TIMEOUT_MILLIS)
            .addAction(android.R.drawable.ic_menu_edit, context.getString(R.string.sms_code_action_fill), fillPendingIntent)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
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