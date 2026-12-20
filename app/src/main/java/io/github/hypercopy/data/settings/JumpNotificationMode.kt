package io.github.hypercopy.data.settings

import io.github.hypercopy.Config

/**
 * 跳转后的提醒方式。
 *
 * 原来是到处比字符串（`mode == Config.JUMP_NOTIFICATION_MODE_MIUI_ISLAND`），
 * 通知协调器里一个人就比了七八次，再加一种模式必然漏改某处、表现成「某种模式下按钮不响应」。
 * 现在类型在数据层，读设置时就转成枚举，各处只对枚举做 when。
 */
enum class JumpNotificationMode(val value: String) {
    None(Config.JUMP_NOTIFICATION_MODE_NONE),
    Normal(Config.JUMP_NOTIFICATION_MODE_NORMAL),
    Live(Config.JUMP_NOTIFICATION_MODE_LIVE),
    MiuiIsland(Config.JUMP_NOTIFICATION_MODE_MIUI_ISLAND),
    MiuiDirect(Config.JUMP_NOTIFICATION_MODE_MIUI_DIRECT),
    ;

    companion object {
        /** 认不出来的值退到「不提醒」：与旧实现一致，坏数据不会突然弹出通知。 */
        fun from(value: String?): JumpNotificationMode =
            entries.firstOrNull { it.value == value } ?: None
    }
}

/**
 * 这台机器上真正生效的提醒方式。
 *
 * 超级岛靠 `miui.focus.*` 参数，只有 MIUI / HyperOS 认；别的系统会把参数整段忽略，
 * 于是「超级岛」实际退化成一个顶着常驻标记的普通通知。原来验证码那侧会先判
 * [io.github.hypercopy.MiuiDevice.supportsFocusNotification]，跳转这侧不判——
 * 同一个前提两处算法不同，用户在不支持的机器上选了超级岛，设置里看着设好了，
 * 首页还写着「超级岛」，实际拿到的只是普通通知。
 *
 * 统一在这里降级：不支持就按实时通知走，渠道、按钮、时限全按同一套。
 */
fun effectiveJumpNotificationMode(
    mode: JumpNotificationMode,
    islandSupported: Boolean,
): JumpNotificationMode = when {
    mode == JumpNotificationMode.MiuiIsland && !islandSupported -> JumpNotificationMode.Normal
    // 复制直达同样是小米私有那套（`com.xiaomi.aicr` + 系统气泡），非小米机器上选了它也
    // 只会在复制后一片安静，连条普通通知都没有。降级到实时通知，至少还看得见。
    mode == JumpNotificationMode.MiuiDirect && !islandSupported -> JumpNotificationMode.Normal
    else -> mode
}

/**
 * 「如果这次要真的发一条通知，按哪个模式发」。
 *
 * 复制直达自己没有通知（气泡归系统），所以设置里存着 [JumpNotificationMode.MiuiDirect] 时，
 * 任何还会走到发通知的路径——包括降级和「大岛到点收成小岛」「点小岛重新展开」这类
 * 半路重发——都该按超级岛走，而不是拿着一个没有渠道的模式去发（那边只会直接 return，
 * 表现成「点了小岛没反应、计时也不重排」）。集中成一个纯函数，省得每处自己写一遍 if。
 */
fun jumpNotificationPostMode(configured: JumpNotificationMode): JumpNotificationMode =
    if (configured == JumpNotificationMode.MiuiDirect) JumpNotificationMode.MiuiIsland else configured

/**
 * 这次复制之后到底做什么：发通知、直接跳过去、还是什么都不做。
 *
 * 以前这三条出路散在 `submit()` 的开头——先判一次复制直达就 return，再判一次「不提醒」直接跳，
 * 剩下的才发通知。三种结果混在同一段 if 里，加一种模式就得把整段重读一遍才能确认没漏；
 * 而且「复制直达绝不发通知」这条刚才真出过错（原来还要先问 hook 活着没有，读不到就降级发岛，
 * 于是系统气泡和我们自己的岛同时冒出来）。压成一个纯函数以后，`submit()` 只剩按结果分派，
 * 这条规矩也能在单测里一次钉住五种模式。
 */
enum class JumpDelivery {
    /** 什么都不发：气泡由系统自己弹，模块只在那边改「打开哪个 App」。 */
    Silent,

    /** 不发通知，直接跳过去。 */
    Launch,

    /** 发一条跳转通知；渠道和按钮由 [jumpNotificationPostMode] 决定。 */
    Notify,
}

fun jumpDelivery(configured: JumpNotificationMode): JumpDelivery = when (configured) {
    JumpNotificationMode.MiuiDirect -> JumpDelivery.Silent
    JumpNotificationMode.None -> JumpDelivery.Launch
    else -> JumpDelivery.Notify
}
