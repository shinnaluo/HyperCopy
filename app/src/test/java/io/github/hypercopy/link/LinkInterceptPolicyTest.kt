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
    fun ignoresLinksTheCallerHandlesItself() {
        // 微信点自己的文章、微博点自己的微博页：Intent 显式指向发起方自己的 WebView，
        // 接管过去会变成「点了一下什么都没发生」，所以放行
        assertFalse(shouldIntercept(caller = "com.tencent.mm", target = "com.tencent.mm"))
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
    fun isWebSchemeOnlyAcceptsHttpFamily() {
        assertTrue(LinkInterceptPolicy.isWebScheme("http"))
        assertTrue(LinkInterceptPolicy.isWebScheme("https"))
        assertFalse(LinkInterceptPolicy.isWebScheme("file"))
        assertFalse(LinkInterceptPolicy.isWebScheme(""))
        assertFalse(LinkInterceptPolicy.isWebScheme(null))
    }
}
