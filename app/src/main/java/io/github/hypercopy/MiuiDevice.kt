package io.github.hypercopy

import android.os.Build

/**
 * 机型判断：小米的焦点通知（超级岛）只在 MIUI / HyperOS 上生效，其他系统上那段
 * `miui.focus.*` 参数会被直接忽略。判断出来是为了让相关开关和服务逻辑别在别人的
 * 手机上装样子。
 */
object MiuiDevice {
    fun supportsFocusNotification(): Boolean {
        // 系统自己知道这台机器开没开超级岛：`persist.sys.feature.island` 就是那个开关。
        // 有些机型（同一个 MIUI/HyperOS 版本号）出厂没带这个特性，或者被 ROM 关掉，
        // 光看厂商名会判成「支持」，设了超级岛实际只拿到普通通知。
        islandFeatureFlag()?.let { return it }
        val manufacturer = Build.MANUFACTURER.orEmpty().lowercase()
        if (manufacturer.contains("xiaomi") ||
            manufacturer.contains("redmi") ||
            manufacturer.contains("poco")
        ) {
            return true
        }
        return miuiVersion() != null
    }

    /** 属性不存在（老系统 / 非小米）或值读不懂时返回 null，交给后面的厂商判断。 */
    private fun islandFeatureFlag(): Boolean? = runCatching {
        val properties = Class.forName("android.os.SystemProperties")
        val get = properties.getMethod("get", String::class.java)
        (get.invoke(null, "persist.sys.feature.island") as? String)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?.toBooleanStrictOrNull()
    }.getOrNull()

    /** `ro.miui.ui.version.name` 只有 MIUI / HyperOS 才有值，拿它兜底判断刷机包。 */
    private fun miuiVersion(): String? = runCatching {
        val properties = Class.forName("android.os.SystemProperties")
        val get = properties.getMethod("get", String::class.java)
        (get.invoke(null, "ro.miui.ui.version.name") as? String)?.takeIf { it.isNotBlank() }
    }.getOrNull()
}