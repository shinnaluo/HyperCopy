package io.github.hypercopy.notify

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.MainActivity

/**
 * 剪贴板监听重建连败、彻底停掉后的那一次提醒。
 *
 * 以前这条路走到尽头只写一条活动记录：用户不主动翻记录就完全不知道监听已经死了，
 * 而首页顶卡看的是「权限 + 模块连着」，照样显示绿色「工作中」——复制什么都不处理，
 * 用户只会怀疑是规则或者 App 的问题。授权码失效那条路早就有通知，这里补齐。
 *
 * 只在「放弃」这一刻发一次：重建过程中的每一次失败都有下一次，不该打扰。
 */
object MonitorStopNotice {
    private const val TAG = "HyperCopy"

    /** 与跳转 2001、验证码 1201、邮箱授权 1202 分开，互不顶替。 */
    const val NOTIFICATION_ID = 1203

    fun post(context: Context, attempts: Int) {
        val app = context.applicationContext
        AppNotificationChannels.ensure(app, AppNotificationChannels.MONITOR_STATUS)
        // 通知被关掉时也没别的办法：活动记录那一条仍旧会写，用户至少还能自己翻到
        if (!AppNotificationChannels.canDeliver(app, AppNotificationChannels.MONITOR_STATUS)) {
            HyperLog.d(TAG, "monitor stop notice not deliverable, event record only")
            return
        }
        val open = PendingIntent.getActivity(
            app,
            NOTIFICATION_ID,
            Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val text = app.getString(R.string.monitor_stopped_text, attempts)
        val notification = NotificationCompat.Builder(app, AppNotificationChannels.MONITOR_STATUS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(app.getString(R.string.monitor_stopped_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        runCatching { NotificationManagerCompat.from(app).notify(NOTIFICATION_ID, notification) }
            .onFailure { HyperLog.d(TAG, "post monitor stop notification failed", it) }
    }
}
