package io.github.hypercopy.link

/**
 * 点链接拦截的判定：这条 startActivity 到底要不要改道到 HyperCopy。
 *
 * 这段逻辑故意做成一个**不碰 Android 的纯函数**，因为它跑在 system_server 里、
 * 每一条 startActivity 都会经过它，出错就是系统进程崩溃。放在这里可以逐条单测，
 * hook 侧只负责把值取出来递进来。
 *
 * 判定口径（全部满足才改道）：
 *
 * 1. 用户在设置里开了「点链接拦截」；
 * 2. 点链接的那个 App 在拦截名单里（名单为空 = 不拦，默认就是空）；
 * 3. 不是我们自己发起的（否则接住链接后自己再 startActivity 会被反复接住）；
 * 4. 是 `ACTION_VIEW` 且 scheme 是 http/https——只碰网页链接，`tbopen://`、
 *    `weixin://` 这类专属 scheme 一律放行，那本来就是它该去的地方；
 * 5. 目标不是我们自己的界面，也不是发起方自己——发起方显式跳向自己的 Activity，
 *    说明这条链接它自己就能处理（微信点自己的文章、微博点自己的微博页），接管过去只会变成
 *    「点了一下，什么也没发生」；
 * 6. 这条链接**命中现有规则的触发条件**。没命中就原样放行——用户点了个我们根本不认识的
 *    链接，凭什么把它接走？这一条也让「点链接拦截」天然复用已有规则的优先级，
 *    不需要另起一套「用哪个 App 打开」的判断。
 */
object LinkInterceptPolicy {

    private const val ACTION_VIEW = "android.intent.action.VIEW"

    fun shouldIntercept(
        enabled: Boolean,
        packages: Set<String>,
        callerPackage: String,
        selfPackage: String,
        action: String?,
        scheme: String?,
        targetPackage: String?,
        url: String?,
        triggerMatched: Boolean,
    ): Boolean {
        if (!enabled) return false
        if (packages.isEmpty()) return false
        if (callerPackage.isBlank()) return false
        // 自己发出去的不再拦：改道后的第二跳（真正打开目标 App）必须能走通
        if (callerPackage == selfPackage) return false
        if (callerPackage !in packages) return false
        if (action != ACTION_VIEW) return false
        if (!isWebScheme(scheme)) return false
        if (targetPackage != null && targetPackage == selfPackage) return false
        // 显式跳向发起方自己（App 内的 WebView 容器）：本来就该在它内部打开，接管是纯粹的误伤
        if (targetPackage != null && targetPackage == callerPackage) return false
        if (url.isNullOrBlank()) return false
        return triggerMatched
    }

    /** http/https，大小写不敏感。 */
    fun isWebScheme(scheme: String?): Boolean {
        if (scheme == null) return false
        return scheme.equals("http", ignoreCase = true) || scheme.equals("https", ignoreCase = true)
    }
}
