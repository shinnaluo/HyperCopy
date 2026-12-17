package io.github.hypercopy.ui.pages.home

import io.github.hypercopy.R

/**
 * 首页顶卡讲的是「现在复制东西会不会被处理」，不是「权限给没给」。
 *
 * 两种监控方式都离不开 system 进程里的 hook：读到的剪贴板文本是 hook 交过来的，
 * 写回剪贴板、发起跳转也都要 hook 去做。所以只给 Shizuku 授权、模块却没在
 * LSPosed 里启用时，监听确实在跑，可跑出来的东西没人接——这不叫「工作中」。
 */
internal fun isMonitorActive(permissionGranted: Boolean, moduleConnected: Boolean): Boolean =
    permissionGranted && moduleConnected

/**
 * 未激活时副标题要说清缺的是哪一项。
 *
 * 原来不看原因，一律写「模块服务未连接」：明明模块连着、只是没给 root 授权时，
 * 这句话是错的，用户会跑去 LSPosed 里翻半天。
 */
internal fun statusSubtitleRes(active: Boolean, moduleConnected: Boolean, batteryUnrestricted: Boolean): Int = when {
    active && !batteryUnrestricted -> R.string.status_battery_abnormal
    active -> R.string.status_module_connected
    !moduleConnected -> R.string.status_module_disconnected
    else -> R.string.permission_missing
}
