package io.github.hypercopy.notify

/**
 * 这条通知到底能不能出现在用户眼前。
 *
 * 三件事全成立才算能发：运行时权限给了、应用级通知开关开着、这条渠道没被单独关掉。
 * 只看权限是不够的——用户把整个 App 的通知关掉、或者只关掉「跳转提醒」那一条渠道时，
 * 权限依旧是「已允许」，`notify()` 也确实执行成功了，只是系统把通知直接丢掉。
 *
 * [channelImportance] 传 null 表示渠道还没建过（一次都没发过），那不算被关，
 * 建出来就是默认重要性。
 */
internal fun canDeliverNotification(
    permissionGranted: Boolean,
    notificationsEnabled: Boolean,
    channelImportance: Int?,
): Boolean {
    if (!permissionGranted) return false
    if (!notificationsEnabled) return false
    // NotificationManager.IMPORTANCE_NONE = 0：用户把这条渠道关了
    return channelImportance == null || channelImportance != 0
}

/**
 * 没填进输入框时，要不要退一步写进剪贴板。
 *
 * 条件只剩两条：没填进去、也没按设置写过剪贴板。
 * 早先还要求「通知发不出去」才兜底，但填入失败最常见的形态恰恰是「码到了、输入框还没出现」，
 * 那时候通知是照常弹得出来的；用户回到页面时长按粘贴比翻通知栏快得多，
 * 通知该弹还是弹，多一份剪贴板兜底并不冲突。
 *
 * 写剪贴板是临时的：用户复制别的东西就覆盖了。相比「什么都没填进去、手里也没码」，
 * 这点代价值得。
 */
internal fun shouldFallbackToClipboard(
    filled: Boolean,
    clipboardWritten: Boolean,
): Boolean = !filled && !clipboardWritten
