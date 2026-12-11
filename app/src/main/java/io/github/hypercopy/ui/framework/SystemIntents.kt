package io.github.hypercopy.ui.framework

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/**
 * 跳系统设置的入口只有这一份。
 *
 * 以前首页一份、AppScreen 又抄了一份通知设置，两处都改过一次才发现其中一处漏改；
 * 现在统一放这里，页面只负责调用。
 */
fun openAppDetails(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

fun openNotificationSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/** 系统的「通知使用权」列表页，这一页没有能直接定位到本应用的深链。 */
fun openNotificationListenerSettings(context: Context) {
    runCatching {
        context.startActivity(
            Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

/**
 * MIUI/HyperOS 的应用权限编辑页。
 *
 * 「验证码安全保护」没有独立总开关，藏在应用权限的「通知类短信」分组里，
 * 所以优先试这个私有 action；没有这个页面的机型返回 false，交给调用方兜底。
 */
fun openMiuiPermissionEditor(context: Context): Boolean = runCatching {
    context.startActivity(
        Intent("miui.intent.action.APP_PERM_EDITOR")
            .putExtra("extra_pkgname", context.packageName)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}.isSuccess


fun openBatterySettings(context: Context) {
    val packageUri = Uri.parse("package:${context.packageName}")
    val intents = listOf(
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri),
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
    )
    for (intent in intents) {
        runCatching {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }.onFailure { throwable ->
            if (throwable !is ActivityNotFoundException) return@onFailure
        }
    }
}

/** 三件套里最容易卡住的是「模块没在作用域里」，所以那一行直接跳到 LSPosed 管理器。 */
fun openLsposedManager(context: Context) {
    val launcher = context.packageManager.getLaunchIntentForPackage("org.lsposed.manager")
    if (launcher == null) {
        openAppDetails(context)
        return
    }
    runCatching { context.startActivity(launcher.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        .onFailure { openAppDetails(context) }
}