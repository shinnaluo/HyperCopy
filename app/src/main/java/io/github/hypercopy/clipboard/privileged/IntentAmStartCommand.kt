package io.github.hypercopy.clipboard.privileged

import android.content.Intent

object IntentAmStartCommand {
    /**
     * 小窗用的 windowingMode：5 = WINDOWING_MODE_FREEFORM。
     *
     * `am start` 自带 `--windowingMode`，走 root 这条路就不用在 App 侧碰任何 ActivityOptions，
     * 也不会被后台启动限制挡住。个别 ROM 的 am 不认这个参数，调用方要能把失败退回全屏。
     */
    const val FREEFORM_WINDOWING_MODE = 5

    fun build(
        intent: Intent,
        userId: Int = 0,
        smallWindow: Boolean = false,
        bounds: FreeformBounds.Box? = null,
    ): String {
        val args = mutableListOf("am", "start", "--user", userId.toString())
        // 放在 -a/-d/-n 前面只是让命令读起来顺：am 的参数与组件顺序无关
        if (smallWindow) args += listOf("--windowingMode", FREEFORM_WINDOWING_MODE.toString())
        // 只给窗口模式时尺寸由系统记着（HyperOS 默认约屏宽三分之一，长链接会被截断），
        // 这里把算好的落位一起带上；个别 am 不认 --bounds 会直接报错，调用方再退回只带窗口模式
        if (smallWindow && bounds != null) {
            args += listOf("--bounds", "${bounds.left},${bounds.top},${bounds.right},${bounds.bottom}")
        }
        intent.action?.takeIf { it.isNotBlank() }?.let { args += listOf("-a", it) }
        intent.dataString?.takeIf { it.isNotBlank() }?.let { args += listOf("-d", it) }
        intent.categories?.forEach { category -> args += listOf("-c", category) }
        intent.component?.flattenToString()?.takeIf { it.isNotBlank() }?.let { args += listOf("-n", it) }
        if (intent.component == null) {
            intent.`package`?.takeIf { it.isNotBlank() }?.let { args += listOf("-p", it) }
        }
        intent.extras?.keySet()?.forEach { key ->
            val value = intent.extras?.get(key)
            if (value is String) args += listOf("--es", key, value)
        }
        return args.joinToString(" ") { shellQuote(it) }
    }

    fun shellQuote(value: String): String = "'" + value.replace("'", "'\\''") + "'"
}
