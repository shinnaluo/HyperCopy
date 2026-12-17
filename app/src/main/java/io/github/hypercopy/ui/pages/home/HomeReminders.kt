package io.github.hypercopy.ui.pages.home

import io.github.hypercopy.Config

/**
 * 首页要不要提醒「邮箱验证码的授权码失效了」。
 *
 * 这件事原来只有一条路通知用户：`MailCodePoller` 在状态从别的值翻成失败时发一条通知。
 * 通知被关（或那条渠道被单独关掉）时，IMAP 就一直在后台失败、一封码也收不到，而 App 里
 * 一声不响——用户只会觉得「最近怎么没验证码了」。首页把它摆出来，不依赖通知。
 *
 * 只提醒这一种失败：网络失败下一轮会自动重试，状态也会自己回到 ok，没必要占版面。
 */
internal fun shouldShowMailAuthReminder(mailCodeEnabled: Boolean, status: String): Boolean =
    mailCodeEnabled && status == Config.MAIL_STATUS_AUTH
