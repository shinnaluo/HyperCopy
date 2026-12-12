package io.github.hypercopy.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import io.github.hypercopy.Config
import io.github.hypercopy.R

/**
 * 通知渠道的唯一定义处。
 *
 * 原来跳转的三个渠道在 `PendingJumpCoordinator` 里按字符串现拼，验证码那条又在
 * `SmsCodeNotifier` 里自己 createChannel；用户在系统设置里看到的是两组互不相干的渠道，
 * 这里统一登记，名字和描述也集中管理。
 */
object AppNotificationChannels {
    const val SMS_CODE = "hypercopy_sms_code"

    /** 邮箱验证码单独一个渠道：有人只想静音邮件那一边，不该连短信一起关掉。 */
    const val MAIL_CODE = "hypercopy_mail_code"
    const val JUMP_NORMAL = "hypercopy_jump_normal"
    const val JUMP_LIVE = "hypercopy_jump_live"
    const val JUMP_ISLAND = "hypercopy_jump_miui_island"

    /**
     * 剪贴板监听前台服务用的常驻通知。
     *
     * id 保持 `clipboard_monitor_service_v2` 不变：渠道重要性只有第一次创建时生效，
     * 换个新 id 等于让用户之前手动设过的"静默"全部作废，会重新弹成高优先级。
     */
    const val FOREGROUND_SERVICE = "clipboard_monitor_service_v2"

    // 邮箱轮询在后台线程发通知，UI 线程也会发验证码通知，这个集合两边都会碰
    private val ready = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    fun idForJumpMode(notificationMode: String): String {
        return when (notificationMode) {
            Config.JUMP_NOTIFICATION_MODE_MIUI_ISLAND -> JUMP_ISLAND
            Config.JUMP_NOTIFICATION_MODE_NORMAL -> JUMP_NORMAL
            else -> JUMP_LIVE
        }
    }

    /** 建一次就够，重复调用每次都是一次系统 IPC。 */
    fun ensure(context: Context, id: String) {
        if (!ready.add(id)) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(id) != null) return
        val quiet = id == FOREGROUND_SERVICE
        // 前台服务是"我在跑"的常驻提示，不能响不能震；其余渠道是给人看的提醒，走 HIGH
        val importance = if (quiet) NotificationManager.IMPORTANCE_MIN else NotificationManager.IMPORTANCE_HIGH
        val channel = NotificationChannel(id, context.getString(nameRes(id)), importance)
            .apply {
                description = context.getString(descriptionRes(id))
                if (quiet) {
                    setShowBadge(false)
                    setSound(null, null)
                    enableVibration(false)
                }
            }
        runCatching { manager.createNotificationChannel(channel) }
            .onFailure { ready.remove(id) }
    }

    private fun nameRes(id: String): Int {
        return when (id) {
            SMS_CODE -> R.string.sms_code_channel_name
            MAIL_CODE -> R.string.mail_code_channel_name
            JUMP_NORMAL -> R.string.notification_channel_jump_normal_name
            JUMP_ISLAND -> R.string.notification_channel_jump_miui_island_name
            FOREGROUND_SERVICE -> R.string.notification_channel_foreground_service_name
            else -> R.string.notification_channel_jump_live_name
        }
    }

    private fun descriptionRes(id: String): Int {
        return when (id) {
            SMS_CODE -> R.string.sms_code_channel_description
            MAIL_CODE -> R.string.mail_code_channel_description
            JUMP_NORMAL -> R.string.notification_channel_jump_normal_description
            JUMP_ISLAND -> R.string.notification_channel_jump_miui_island_description
            FOREGROUND_SERVICE -> R.string.notification_channel_foreground_service_description
            else -> R.string.notification_channel_jump_live_description
        }
    }
}