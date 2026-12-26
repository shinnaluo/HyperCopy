package io.github.hypercopy.ui.pages.home

import android.content.Context
import android.app.NotificationManager
import io.github.hypercopy.notify.AppNotificationChannels

/**
 * 首页「通知权限」那一行到底该说已授予还是权限不足。
 *
 * 以前只看应用级开关：用户在系统设置里把「跳转提醒」或「短信验证码」那条渠道单独
 * 调成「关闭」，应用级开关仍是开着，首页照旧显示「已授权」，可通知一条也出不来——
 * 而发送端（`canPostJumpNotification`）是先查渠道的，两边算的是两回事。
 *
 * 这里补上同一份判断：某条真会用到、却被关掉的渠道，要把名字说出来，
 * 用户才知道该去系统设置里点哪一条，而不是反复开关总开关。
 */

/** `NotificationManager.IMPORTANCE_NONE`：用户把整条渠道关掉了。 */
internal const val CHANNEL_IMPORTANCE_NONE = 0

/**
 * 当前设置下真的会往哪几条渠道发通知。
 *
 * 提醒方式选「不提醒」时跳转那条渠道根本不出现，也就不该拿它的状态去报警；
 * 短信、邮箱各自开关关着时同理。
 *
 * 「目标应用被冻结」那条没有开关，只要命中的目标被停用就会发（`FrozenTargetNotice`），
 * 所以它永远算在用；而且发不出去时那条通知是**静默丢掉**的（`canDeliver` 不过就 return，
 * 连 Toast 都没有），用户只会觉得「复制了没反应」——这正是这一行要提前说清的那种情况。
 * 排最后：它最不常命中，前面几条才是天天用的提醒。
 */
internal fun inUseNotificationChannels(
    jumpChannelId: String?,
    smsCodeEnabled: Boolean,
    mailCodeEnabled: Boolean,
): List<String> = buildList {
    jumpChannelId?.let { add(it) }
    if (smsCodeEnabled) add(AppNotificationChannels.SMS_CODE)
    if (mailCodeEnabled) add(AppNotificationChannels.MAIL_CODE)
    add(AppNotificationChannels.FROZEN_TARGET)
}

/**
 * 这几条渠道里第一条被关掉的。
 *
 * [importanceOf] 返回 null 表示渠道还没建过（一次都没发过，或刚好切过来）——
 * 那不算被关，建出来就是默认重要性。
 */
internal fun firstBlockedChannel(
    channelIds: List<String>,
    importanceOf: (String) -> Int?,
): String? = channelIds.firstOrNull { importanceOf(it) == CHANNEL_IMPORTANCE_NONE }

/** 上面那条的实机版本：一次系统 IPC 一渠道，只在首页刷状态时跑。 */
internal fun firstBlockedNotificationChannel(context: Context, channelIds: List<String>): String? {
    if (channelIds.isEmpty()) return null
    val manager = runCatching { context.getSystemService(NotificationManager::class.java) }.getOrNull() ?: return null
    return firstBlockedChannel(channelIds) { id ->
        runCatching { manager.getNotificationChannel(id)?.importance }.getOrNull()
    }
}
