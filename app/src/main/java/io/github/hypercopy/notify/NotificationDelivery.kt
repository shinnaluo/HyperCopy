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
 * 验证码到最后没人看得到时，要不要退一步写进剪贴板。
 *
 * 前提是这条码既没填进输入框、也没按设置写进剪贴板，而通知又发不出去
 * （整个 App 的通知被关、或验证码渠道被关掉）。这时候超级岛也出不来，
 * 用户能看到的只剩活动记录——他得主动打开 App 才找得到码，等于「验证码没来」。
 *
 * 写剪贴板是这里唯一还能把码递到用户手里的手段，而且是临时的：
 * 用户复制别的东西就覆盖了。相比「什么都不发生」，这点代价值得。
 */
internal fun shouldFallbackToClipboard(
    filled: Boolean,
    clipboardWritten: Boolean,
    notificationDeliverable: Boolean,
): Boolean = !filled && !clipboardWritten && !notificationDeliverable
