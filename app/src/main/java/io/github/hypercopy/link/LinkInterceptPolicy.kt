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
 * 5. 目标不是我们自己的界面；
 * 6. 这条链接**命中规则的触发条件**。没命中就原样放行——用户点了个我们根本不认识的
 *    链接，凭什么把它接走？这一条也让「点链接拦截」天然复用已有规则的优先级，
 *    不需要另起一套「用哪个 App 打开」的判断；
 * 7. 这次点击没有被「按应用排除」（[LinkInterceptExclusions]）放行。这一条最后才判，
 *    因为排除的是「用户在这个 App 里就想让它自己开」的那几类地址，它比规则命中更贴近意图。
 *
 * 第 5 条有一个例外，也是 1.4.0 补上的一类：**应用把自己的网页容器打开**
 * （`targetPackage == callerPackage`，微信点聊天里的链接就是这种——它不发 `ACTION_VIEW`，
 * 而是直接起自己的 WebView 页面，url 塞在 extras 里）。这种「本来要在它内部打开」的情况，
 * 只有命中**指向具体 App** 的规则才接管；只命中浏览器兜底（规则包里那条 `https?://`）就放行。
 * 差别很实际：前者是「用户就是想直接去那个 App」，后者接管等于把应用里每个网页都弹去浏览器。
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
        /**
         * 发起方是不是在开自己的网页容器（`targetPackage == callerPackage`）。
         *
         * 这条路上 Intent 通常没有 action（组件直接指向它自己的浏览器页），url 也不在 data 里，
         * 判定和计数规则交给下面两个参数。
         */
        selfContainer: Boolean = false,
        /** 命中的规则是不是指向某个具体 App（目标不是通用浏览器）。 */
        appTargetMatched: Boolean = false,
        /**
         * 这次点击被「按应用排除」放行（[LinkInterceptExclusions]）。
         *
         * 放在最后当一票否决：排除项的语义就是「在这个 App 里这条链接别管」，
         * 它比规则命中更接近用户意图，所以不看 triggerMatched 是什么。
         */
        excluded: Boolean = false,
    ): Boolean {
        if (!enabled) return false
        if (packages.isEmpty()) return false
        if (callerPackage.isBlank()) return false
        // 自己发出去的不再拦：改道后的第二跳（真正打开目标 App）必须能走通
        if (callerPackage == selfPackage) return false
        if (callerPackage !in packages) return false
        if (excluded) return false
        if (action != ACTION_VIEW && !(selfContainer && action == null)) return false
        if (!isWebScheme(scheme)) return false
        if (targetPackage != null && targetPackage == selfPackage) return false
        if (url.isNullOrBlank()) return false
        if (selfContainer) {
            // 自家的网页容器：只有「去某个具体 App」才算接管理由，浏览器兜底不参与
            return appTargetMatched
        }
        return triggerMatched
    }

    /** http/https，大小写不敏感。 */
    fun isWebScheme(scheme: String?): Boolean {
        if (scheme == null) return false
        return scheme.equals("http", ignoreCase = true) || scheme.equals("https", ignoreCase = true)
    }
}
