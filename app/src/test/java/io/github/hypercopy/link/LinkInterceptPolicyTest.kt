package io.github.hypercopy.link

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 点链接拦截的判定口径。
 *
 * 这些用例钉的是「什么情况下**不能**拦」——hook 跑在 system_server 里，多拦一次就是改坏别人一次跳转，
 * 所以每一条否决理由都单独来一个用例。
 */
class LinkInterceptPolicyTest {

    private val self = "io.github.hypercopy"

    private fun shouldIntercept(
        enabled: Boolean = true,
        packages: Set<String> = setOf("com.tencent.mm"),
        caller: String = "com.tencent.mm",
        action: String? = "android.intent.action.VIEW",
        scheme: String? = "https",
        target: String? = "com.android.browser",
        url: String? = "https://m.tb.cn/h.abc",
        triggerMatched: Boolean = true,
        selfContainer: Boolean = false,
        appTargetMatched: Boolean = false,
        excluded: Boolean = false,
    ): Boolean = LinkInterceptPolicy.shouldIntercept(
        enabled = enabled,
        packages = packages,
        callerPackage = caller,
        selfPackage = self,
        action = action,
        scheme = scheme,
        targetPackage = target,
        url = url,
        triggerMatched = triggerMatched,
        selfContainer = selfContainer,
        appTargetMatched = appTargetMatched,
        excluded = excluded,
    )

    @Test
    fun interceptsWhenEverythingLinesUp() {
        assertTrue(shouldIntercept())
    }

    @Test
    fun staysOffWhenFeatureDisabled() {
        assertFalse(shouldIntercept(enabled = false))
    }

    @Test
    fun emptyAppListNeverIntercepts() {
        // 默认就是空名单：不能因为「开关打开了」就拦全世界的链接
        assertFalse(shouldIntercept(packages = emptySet()))
    }

    @Test
    fun ignoresAppsOutsideTheList() {
        assertFalse(shouldIntercept(caller = "com.tencent.mobileqq"))
    }

    @Test
    fun ignoresUnknownCaller() {
        assertFalse(shouldIntercept(caller = ""))
    }

    @Test
    fun neverInterceptsItsOwnLaunch() {
        // 改道后的第二跳是从我们自己的 Activity 发出去的，必须放行，否则会无限套娃
        assertFalse(shouldIntercept(packages = setOf(self), caller = self))
    }

    @Test
    fun ignoresItsOwnActivityEvenWhenCallerMatches() {
        assertFalse(shouldIntercept(target = self))
    }

    @Test
    fun `自家网页容器只认具体 App 的规则`() {
        // 微信点聊天里的链接走的是它自己的网页容器（组件指向自己、url 在 extras 里，没有 action）。
        // 这时只有「命中指向具体 App 的规则」才算接管理由：浏览器兜底规则一旦也算数，
        // 微信里每个网页都会被弹去浏览器，等于把微信的浏览功能拆了。
        val wechat = "com.tencent.mm"
        assertFalse(
            shouldIntercept(
                caller = wechat,
                target = wechat,
                url = "https://mp.weixin.qq.com/s/abc",
                action = null,
                triggerMatched = true,
                selfContainer = true,
                appTargetMatched = false,
            ),
        )
        assertTrue(
            shouldIntercept(
                caller = wechat,
                target = wechat,
                url = "https://github.com/hosizoraru/KeiOS",
                action = null,
                triggerMatched = true,
                selfContainer = true,
                appTargetMatched = true,
            ),
        )
    }

    @Test
    fun `自家网页容器没命中任何规则时照旧在应用内打开`() {
        assertFalse(
            shouldIntercept(
                caller = "com.tencent.mm",
                target = "com.tencent.mm",
                url = "https://mp.weixin.qq.com/s/abc",
                action = null,
                triggerMatched = false,
                selfContainer = true,
                appTargetMatched = false,
            ),
        )
    }

    @Test
    fun `自家网页容器要真的抓到链接才拦`() {
        assertFalse(
            shouldIntercept(
                caller = "com.tencent.mm",
                target = "com.tencent.mm",
                url = null,
                action = null,
                selfContainer = true,
                appTargetMatched = true,
            ),
        )
    }

    @Test
    fun `跨 App 的跳转仍按全量触发判断`() {
        // QQ 点链接丢给系统、通知里 openUrl、服务里 startActivity：规则认得就接管，
        // 不看目标是不是具体 App——这条口径从 1.2.0 起就是这样，别被「自家容器」那条改坏
        val qq = setOf("com.tencent.mobileqq")
        assertTrue(shouldIntercept(caller = "com.tencent.mobileqq", packages = qq, target = null))
        // 反过来说，自家容器那套（action 为空 + 只有浏览器兜底）也不能漏到跨 App 上
        assertFalse(
            shouldIntercept(caller = "com.tencent.mobileqq", packages = qq, target = null, action = null),
        )
    }

    @Test
    fun onlyHandlesViewAction() {
        assertFalse(shouldIntercept(action = "android.intent.action.SEND"))
        assertFalse(shouldIntercept(action = null))
    }

    @Test
    fun onlyHandlesWebSchemes() {
        assertFalse(shouldIntercept(scheme = "tbopen"))
        assertFalse(shouldIntercept(scheme = "weixin"))
        assertFalse(shouldIntercept(scheme = "intent"))
        assertFalse(shouldIntercept(scheme = null))
        assertTrue(shouldIntercept(scheme = "HTTP"))
        assertTrue(shouldIntercept(scheme = "Https"))
    }

    @Test
    fun requiresTriggerMatch() {
        // 没有规则认得这条链接就原样放行，这是和「什么链接都拦」的分界线
        assertFalse(shouldIntercept(triggerMatched = false))
    }

    @Test
    fun requiresNonBlankUrl() {
        assertFalse(shouldIntercept(url = ""))
        assertFalse(shouldIntercept(url = null))
    }

    @Test
    fun componentlessIntentStillWorks() {
        // 没有指定组件（交给系统挑浏览器）的链接同样要能拦
        assertTrue(shouldIntercept(target = null))
    }

    @Test
    fun excludedLinkIsLeftToTheApp() {
        // 「按应用排除」是一票否决：规则命中、目标明确也不接管，让它自己在应用里打开
        assertFalse(shouldIntercept(excluded = true))
        assertFalse(shouldIntercept(selfContainer = true, appTargetMatched = true, excluded = true))
        assertTrue(shouldIntercept(excluded = false))
    }

    @Test
    fun isWebSchemeOnlyAcceptsHttpFamily() {
        assertTrue(LinkInterceptPolicy.isWebScheme("http"))
        assertTrue(LinkInterceptPolicy.isWebScheme("https"))
        assertFalse(LinkInterceptPolicy.isWebScheme("file"))
        assertFalse(LinkInterceptPolicy.isWebScheme(""))
        assertFalse(LinkInterceptPolicy.isWebScheme(null))
    }
}
