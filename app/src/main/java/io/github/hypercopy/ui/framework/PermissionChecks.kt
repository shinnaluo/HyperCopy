package io.github.hypercopy.ui.framework

import android.content.Context
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import android.os.PowerManager

/**
 * 权限检查只有这一份。
 *
 * 之前 `areNotificationsEnabled` / `isBatteryUnrestricted` 是 HomePage 里的私有函数，
 * 诊断页想显示同一批状态只能照抄，抄完两边就可能判得不一样。
 */
fun areNotificationsEnabled(context: Context): Boolean =
    NotificationManagerCompat.from(context.applicationContext).areNotificationsEnabled()

fun isBatteryUnrestricted(context: Context): Boolean {
    val powerManager = context.getSystemService(PowerManager::class.java) ?: return true
    return powerManager.isIgnoringBatteryOptimizations(context.packageName)
}

fun overlayGranted(context: Context): Boolean = Settings.canDrawOverlays(context)