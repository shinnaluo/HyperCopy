package io.github.hypercopy.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import androidx.core.app.NotificationManagerCompat
import io.github.hypercopy.R
import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.ui.framework.isPermissionGranted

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

    /** 监听意外停掉的提醒：和前台服务那条「我在跑」分开，后者是静默的最小重要性。 */
    const val MONITOR_STATUS = "hypercopy_monitor_status"

    /** 目标应用被冻结的提醒：带一个「解冻并打开」的动作，和监听状态那类只告知的通知分渠道。 */
    const val FROZEN_TARGET = "hypercopy_frozen_target"

    // 邮箱轮询在后台线程发通知，UI 线程也会发验证码通知，这个集合两边都会碰
    private val ready = java.util.Collections.synchronizedSet(mutableSetOf<String>())

    /**
     * 某种跳转提醒方式落在哪个渠道；「不提醒」没有渠道，返回 null。
     *
     * 以前是按字符串比对、`else` 一律当实时通知，传进来一个 `none` 或写错的值都会
     * 落到实时渠道上——现在只有这四种枚举值，漏写一种编译就过不去。
     */
    fun idForJumpMode(mode: JumpNotificationMode): String? = when (mode) {
        JumpNotificationMode.None -> null
        JumpNotificationMode.Normal -> JUMP_NORMAL
        JumpNotificationMode.Live -> JUMP_LIVE
        JumpNotificationMode.MiuiIsland -> JUMP_ISLAND
    }

    /**
     * 用户选中某种提醒方式时就把它的渠道建出来。
     *
     * 渠道原来只在「真发第一条通知」时才建，于是刚切到超级岛、还一次都没触发过跳转的人，
     * 去系统设置里想单独调这条提醒会发现根本没有它，只看到上一次用过的那个旧渠道，
     * 看起来像是切换没生效。切换时建出来，系统列表里看到的就是当前正在用的那一条。
     */
    fun ensureForMode(context: Context, mode: JumpNotificationMode) {
        val id = idForJumpMode(mode) ?: return
        ensure(context, id)
    }

    /** 建一次就够，重复调用每次都是一次系统 IPC。 */
    fun ensure(context: Context, id: String) {
        if (!ready.add(id)) return
        val manager = context.getSystemService(NotificationManager::class.java)
        if (manager == null) {
            // 拿不到服务不能算「已经建过」，否则这个进程里再也不会重试
            ready.remove(id)
            return
        }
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

    /**
     * 渠道的显示名资源。别处要指认「是哪一条渠道被关了」时用同一份名字，
     * 免得首页自己再写一套中文名，改一处忘一处。
     */
    /**
     * 发给这条渠道的通知现在能不能落到用户眼前。
     *
     * 权限给了、应用级开关开着、这条渠道没被单独关掉，三者缺一不可——只看
     * `checkSelfPermission` 会漏掉后两种：`notify()` 照样成功，系统直接把通知丢掉。
     */
    fun canDeliver(context: Context, id: String): Boolean {
        // minSdk 33 起 POST_NOTIFICATIONS 是运行时权限，没有「低版本默认允许」这条路可走
        val granted = isPermissionGranted(context, Manifest.permission.POST_NOTIFICATIONS)
        val enabled = runCatching { NotificationManagerCompat.from(context).areNotificationsEnabled() }.getOrDefault(true)
        val importance = runCatching {
            context.getSystemService(NotificationManager::class.java)?.getNotificationChannel(id)?.importance
        }.getOrNull()
        return canDeliverNotification(granted, enabled, importance)
    }

    fun nameRes(id: String): Int {
        return when (id) {
            SMS_CODE -> R.string.sms_code_channel_name
            MAIL_CODE -> R.string.mail_code_channel_name
            JUMP_NORMAL -> R.string.notification_channel_jump_normal_name
            JUMP_ISLAND -> R.string.notification_channel_jump_miui_island_name
            FOREGROUND_SERVICE -> R.string.notification_channel_foreground_service_name
            MONITOR_STATUS -> R.string.notification_channel_monitor_status_name
            FROZEN_TARGET -> R.string.frozen_target_channel_name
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
            MONITOR_STATUS -> R.string.notification_channel_monitor_status_description
            FROZEN_TARGET -> R.string.frozen_target_channel_description
            else -> R.string.notification_channel_jump_live_description
        }
    }
}
