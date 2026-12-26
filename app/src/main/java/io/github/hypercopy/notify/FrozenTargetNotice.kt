package io.github.hypercopy.notify

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.hypercopy.HyperLog
import io.github.hypercopy.HyperLog.TAG
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.handling.FrozenTargetReceiver

/**
 * 规则命中了、但有一步走不通时的提示不该只有一句 Toast：Toast 一闪就没了，
 * 而且「目标被冻结」这种事，光说没有任何用。
 *
 * 这条通知带一个「解冻并打开」的动作，点正文则去应用详情页——没给 root 的人
 * 也能照着系统里的开关自己启用。只在诊断记录里补一行说明的做法已经试过了：
 * 用户看不到记录，只会觉得「我复制了它没反应」。
 */
object FrozenTargetNotice {

    /** 与跳转 2001、验证码 1201、邮箱授权 1202、监听停止 1203 分开。 */
    const val NOTIFICATION_ID = 1204

    /**
     * 发这条提醒。返回 false 表示通知没能落到用户眼前（渠道被关、通知权限没给、
     * 或 `notify()` 抛了），调用方得自己补一句别的话——不然用户只有「复制了没反应」。
     */
    fun post(context: Context, packageName: String, label: String, text: String, source: String): Boolean {
        val app = context.applicationContext
        if (packageName.isBlank()) return false
        AppNotificationChannels.ensure(app, AppNotificationChannels.FROZEN_TARGET)
        if (!AppNotificationChannels.canDeliver(app, AppNotificationChannels.FROZEN_TARGET)) {
            HyperLog.d(TAG, "frozen target notice not deliverable, skip")
            return false
        }
        val unfreeze = PendingIntent.getBroadcast(
            app,
            NOTIFICATION_ID,
            Intent(app, FrozenTargetReceiver::class.java)
                .setAction(FrozenTargetReceiver.ACTION_UNFREEZE)
                .putExtra(FrozenTargetReceiver.EXTRA_PACKAGE, packageName)
                .putExtra(FrozenTargetReceiver.EXTRA_TEXT, text)
                .putExtra(FrozenTargetReceiver.EXTRA_SOURCE, source),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val details = PendingIntent.getActivity(
            app,
            NOTIFICATION_ID,
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(Uri.fromParts("package", packageName, null))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(app, AppNotificationChannels.FROZEN_TARGET)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(app.getString(R.string.frozen_target_title, label))
            .setContentText(app.getString(R.string.frozen_target_text))
            .setStyle(NotificationCompat.BigTextStyle().bigText(app.getString(R.string.frozen_target_text)))
            .setContentIntent(details)
            .addAction(0, app.getString(R.string.frozen_target_action_unfreeze), unfreeze)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
        return runCatching { NotificationManagerCompat.from(app).notify(NOTIFICATION_ID, notification) }
            .onFailure { HyperLog.d(TAG, "post frozen target notice failed", it) }
            .isSuccess
    }
}
