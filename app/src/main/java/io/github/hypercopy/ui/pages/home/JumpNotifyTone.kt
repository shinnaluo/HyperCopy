package io.github.hypercopy.ui.pages.home

import io.github.hypercopy.data.settings.JumpNotificationMode

/**
 * 首页「跳转通知」那一行该怎么上色。
 *
 * 这一行原来固定绿色（`ready = true`），可「不提示」是用户自己把跳转通知关掉了——
 * 绿勾配着「不提示」读起来像「跳转通知一切正常」，用户回头排查「为什么复制链接没弹提示」
 * 时正好被这一行骗过去。
 *
 * 但它也不该报警（黄色）：关掉是用户的选择，不是配置出错。所以多一档中性色，
 * 只把当前设置如实陈述出来。
 */
internal enum class JumpNotifyTone { Ready, Neutral }

internal fun jumpNotifyTone(mode: JumpNotificationMode): JumpNotifyTone =
    if (mode == JumpNotificationMode.None) JumpNotifyTone.Neutral else JumpNotifyTone.Ready
