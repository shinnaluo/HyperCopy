package io.github.hypercopy

import android.os.Build

/**
 * 机型判断：小米的焦点通知（超级岛）只在 MIUI / HyperOS 上生效，其他系统上那段
 * `miui.focus.*` 参数会被直接忽略。判断出来是为了让相关开关和服务逻辑别在别人的
 * 手机上装样子。
 */
object MiuiDevice {
    fun supportsFocusNotification(): Boolean {
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        if (manufacturer.contains("xiaomi") ||
            manufacturer.contains("redmi") ||
            manufacturer.contains("poco")
        ) {
            return true
        }
        return miuiVersion() != null
    }

    /** `ro.miui.ui.version.name` 只有 MIUI / HyperOS 才有值，拿它兜底判断刷机包。 */
    private fun miuiVersion(): String? = runCatching {
        val properties = Class.forName("android.os.SystemProperties")
        val get = properties.getMethod("get", String::class.java)
        (get.invoke(null, "ro.miui.ui.version.name") as? String)?.takeIf { it.isNotBlank() }
    }.getOrNull()
}