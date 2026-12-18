package io.github.hypercopy.notify

import io.github.hypercopy.data.settings.JumpNotificationMode

/**
 * 这条通知要不要先断一下 `com.xiaomi.xmsf` 的网络再发。
 *
 * 断网这套东西不便宜：Shizuku 下要 fork 一个 `app_process`、等它就绪（最多 1.5 秒），
 * 发完还要等它退出。它只在「超级岛 + Shizuku + 用户开了绕过岛限制」时才用得上，
 * 而且只对**这条通知的第一次出现**有意义——收成小岛、再展开都是同一条通知在更新内容，
 * 断网窗口早就过去了，再 fork 一次只是把用户正要点的那两个按钮往后拖。
 */
fun shouldStartIslandNetworkBlock(
    mode: JumpNotificationMode,
    shizukuMode: Boolean,
    bypassEnabled: Boolean,
    alreadyPosted: Boolean,
): Boolean = mode == JumpNotificationMode.MiuiIsland &&
    shizukuMode &&
    bypassEnabled &&
    !alreadyPosted
