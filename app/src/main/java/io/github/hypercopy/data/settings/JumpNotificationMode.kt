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
    ;

    companion object {
        /** 认不出来的值退到「不提醒」：与旧实现一致，坏数据不会突然弹出通知。 */
        fun from(value: String?): JumpNotificationMode =
            entries.firstOrNull { it.value == value } ?: None
    }
}
