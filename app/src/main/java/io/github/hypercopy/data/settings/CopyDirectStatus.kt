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
 * hook 侧挂上时会把结果写进共享 prefs（`ok:<类名>` 或失败原因），这里只读它。
 *
 * 曾经还有一个 `isActive()`，用来「读不到就降级发岛」。那条路已经整条去掉了：
 * 它会让系统气泡和我们的岛同时出现，现在分派完全交给 `jumpDelivery`（见
 * `PendingJumpCoordinator`）。留着这个没人调的判定只会让人以为降级还在。
 */
object CopyDirectStatus {

    fun state(service: XposedService?): String? = runCatching {
        service?.getRemotePreferences(Config.PREFS_NAME)?.getString(Config.KEY_COPY_DIRECT_STATE, null)
    }.getOrNull()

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
