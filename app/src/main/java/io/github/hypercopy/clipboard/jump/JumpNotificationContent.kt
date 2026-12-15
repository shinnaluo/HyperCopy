package io.github.hypercopy.clipboard.jump

/**
 * 一条跳转通知/大岛要显示什么、留多久、挂不挂按钮。
 *
 * 这几条判断原来埋在 `postNotification` 里（标题回退、候选条数追加、收缩时不挂按钮、
 * 超时跟着阶段走），和发通知的代码搅在一起，只能真机看；抽出来后是纯函数，可以直接单测。
 */
internal data class JumpNotificationContent(
    val title: String,
    val content: String,
    val windowMillis: Long,
    val showActions: Boolean,
)

/**
 * @param appLabel 目标应用名，取不到时退回「跳转」这类通用标题
 * @param jumpTitle 规则给出的目标标题，空着时退回通用正文
 * @param choiceCount 候选目标个数；大于 1 时正文尾上「共 N 个目标」
 * @param collapsed 是否已收成小岛：小岛没有按钮位置，也不再能换目标
 * @param moreSuffix 已经用 `choiceCount` 拼好的「，共 N 个目标」；只有一个目标时传空串
 */
internal fun jumpNotificationContent(
    appLabel: String,
    jumpTitle: String,
    choiceCount: Int,
    collapsed: Boolean,
    fallbackTitle: String,
    fallbackText: String,
    moreSuffix: String,
    expireMillis: Long,
    smallExpireMillis: Long,
    choiceExpireMillis: Long,
): JumpNotificationContent {
    val title = appLabel.ifBlank { fallbackTitle }
    val content = jumpTitle.ifBlank { fallbackText } + moreSuffix
    // 超时跟着阶段走：小岛只留 5 秒，大岛留 8 秒（单候选还是 5 秒）。多留 1 秒余量，
    // 收成小岛/展开都是重发同一条通知，别让系统抢在重发前撤掉闪一下。
    val windowMillis = when {
        collapsed -> smallExpireMillis + 1_000L
        choiceCount > 1 -> choiceExpireMillis + 1_000L
        else -> expireMillis
    }
    return JumpNotificationContent(
        title = title,
        content = content,
        windowMillis = windowMillis,
        showActions = !collapsed,
    )
}