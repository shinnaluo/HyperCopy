package io.github.hypercopy.ui.framework

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat

/**
 * 运行时权限「该不该再去要一次」只在这里判断。
 *
 * 以前每个开关各写一段：有的先查有没有授予，有的不查直接 `launch`——已经授权的情况下
 * 每次拨开关都会白跑一次授权回调；`minSdk` 是 33，`POST_NOTIFICATIONS` 一定存在，
 * 各处还在写 `SDK_INT >= TIRAMISU`，那些判断永远是 true，读代码时反倒像「还有更低版本要照顾」。
 */
internal fun shouldRequestPermission(granted: Boolean): Boolean = !granted

internal fun isPermissionGranted(context: Context, permission: String): Boolean =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

/** 通知权限：验证码、跳转提醒、监听状态提醒全靠它，没有就等于全哑。 */
internal fun notificationPermissionNeeded(context: Context): Boolean =
    shouldRequestPermission(isPermissionGranted(context, Manifest.permission.POST_NOTIFICATIONS))

/** 短信权限只是兜底通道：system_server 那条路不需要它。 */
internal fun smsPermissionNeeded(context: Context): Boolean =
    shouldRequestPermission(isPermissionGranted(context, Manifest.permission.RECEIVE_SMS))
