package io.github.hypercopy.data.settings

import io.github.hypercopy.Config
import io.github.libxposed.service.XposedService

/**
 * 复制直达 hook 现在是不是真的在跑。
 *
 * 这个模式没有自己的通知：气泡由系统弹，模块只负责改「打开哪个 App」。
 * 所以一旦 hook 没装上（用户没在 LSPosed 里勾 `com.xiaomi.aicr`、或者那一版改了类结构），
 * 表现就是「复制之后一片安静」——比选错模式还难查。
 *
 * hook 侧挂上时会把结果写进共享 prefs（`ok:<类名>` 或失败原因），这里只读它：
 * 拿不到、或者不是 `ok` 开头的，调用方就该退回超级岛/普通通知，而不是什么都不发。
 */
object CopyDirectStatus {

    private const val OK_PREFIX = "ok"

    fun state(service: XposedService?): String? = runCatching {
        service?.getRemotePreferences(Config.PREFS_NAME)?.getString(Config.KEY_COPY_DIRECT_STATE, null)
    }.getOrNull()

    fun isActive(service: XposedService?): Boolean = state(service).orEmpty().startsWith(OK_PREFIX)

    /**
     * 系统到底有没有调用过入口方法。
     *
     * [state] 只能说「hook 挂上了」，说不清「系统会不会走这条路」——挂上了但系统从来不调，
     * 表现和没挂上一模一样。这条是 aicr 进程里第一次被调用时写下的，空表示「还没被调用过」。
     */
    fun called(service: XposedService?): String? = runCatching {
        service?.getRemotePreferences(Config.PREFS_NAME)
            ?.getString(Config.KEY_COPY_DIRECT_CALL, null)
            ?.takeIf { it.isNotBlank() }
    }.getOrNull()
}
