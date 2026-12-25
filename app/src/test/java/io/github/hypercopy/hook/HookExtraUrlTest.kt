package io.github.hypercopy.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 从 Intent extras 里认出「这次要打开的网页」。
 *
 * 这条链路补的是微信：点聊天里的链接时它不发 `ACTION_VIEW`，而是起自己的网页容器、
 * 把地址放进 extras（`rawUrl`）。在此之前，这类跳转在 hook 侧完全看不到 data，
 * 于是永远拦不到——用户看到的就是「微信里点 GitHub 链接，还在微信内置浏览器里打开」。
 */
class HookExtraUrlTest {

    @Test
    fun `微信原始地址优先`() {
        val url = HookExtraUrl.pickUrl(
            mapOf(
                "rawUrl" to "https://github.com/hosizoraru/KeiOS",
                "url" to "https://weixin.qq.com/help",
            ),
        )
        assertEquals("https://github.com/hosizoraru/KeiOS", url)
    }

    @Test
    fun `只有 url 时也能取到`() {
        assertEquals(
            "https://github.com/hosizoraru/KeiOS",
            HookExtraUrl.pickUrl(mapOf("url" to "https://github.com/hosizoraru/KeiOS")),
        )
    }

    @Test
    fun `未知键名里那条链接也能兜住`() {
        // QQ 之类会自己起名（shareLink / jump_url / whatever）：键名猜不到时按值判断
        assertEquals(
            "https://www.coolapk.com/apk/12345",
            HookExtraUrl.pickUrl(mapOf("title" to "酷安", "shareLink" to "https://www.coolapk.com/apk/12345")),
        )
    }

    @Test
    fun `整段正文不算链接`() {
        // 分享出去的常常是一整段聊天记录或摘要，中间夹着链接：整段拿去跳只会打开 404
        val text = "快看这个 https://github.com/hosizoraru/KeiOS 挺有意思的"
        assertNull(HookExtraUrl.pickUrl(mapOf("url" to text)))
    }

    @Test
    fun `换行同样挡掉`() {
        assertNull(HookExtraUrl.pickUrl(mapOf("rawUrl" to "https://a.com/x\nhttps://b.com/y")))
    }

    @Test
    fun `非网页 scheme 一律不取`() {
        // 微信自己的 `weixin://`、淘宝的 `tbopen://` 是专属 scheme，本来就该原样走
        assertNull(HookExtraUrl.pickUrl(mapOf("url" to "weixin://dl/feedback")))
        assertNull(HookExtraUrl.pickUrl(mapOf("url" to "tbopen://m.taobao.com/tbopen/index.html")))
        assertNull(HookExtraUrl.pickUrl(mapOf("url" to "javascript:alert(1)")))
    }

    @Test
    fun `大小写与首尾空白都不影响`() {
        // 只削首尾空白，不改写链接本身：大小写、参数顺序都要原样交给后面那条链路
        assertEquals(
            "HTTPS://github.com/hosizoraru/KeiOS",
            HookExtraUrl.pickUrl(mapOf("rawUrl" to "  HTTPS://github.com/hosizoraru/KeiOS  ")),
        )
    }

    @Test
    fun `超长的不当链接`() {
        val longUrl = "https://a.com/" + "x".repeat(4096)
        assertNull(HookExtraUrl.pickUrl(mapOf("url" to longUrl)))
    }

    @Test
    fun `空 extras 返回空`() {
        assertNull(HookExtraUrl.pickUrl(emptyMap()))
        assertNull(HookExtraUrl.pickUrl(mapOf("url" to "")))
        assertNull(HookExtraUrl.pickUrl(mapOf("url" to "   ")))
    }

    @Test
    fun `标题排在链接前面也不影响取值`() {
        // LinkedHashMap 的顺序就是 Bundle 的遍历顺序：先遇到的是「标题」，不能被当成链接
        val extras = linkedMapOf(
            "title" to "hosizoraru/KeiOS",
            "desc" to "GitHub - hosizoraru/KeiOS",
            "rawUrl" to "https://github.com/hosizoraru/KeiOS",
        )
        assertEquals("https://github.com/hosizoraru/KeiOS", HookExtraUrl.pickUrl(extras))
    }

    @Test
    fun `地址藏在内嵌 Bundle 里也能取到`() {
        // 有些客户端不把地址平铺在 extras 上，而是 putExtra(name, bundle)
        assertEquals(
            "https://github.com/hosizoraru/KeiOS",
            HookExtraUrl.pickUrl(
                mapOf("title" to "GitHub"),
                listOf(mapOf("rawUrl" to "https://github.com/hosizoraru/KeiOS")),
            ),
        )
    }

    @Test
    fun `顶层有地址时内嵌不参与`() {
        assertEquals(
            "https://example.com/top",
            HookExtraUrl.pickUrl(
                mapOf("url" to "https://example.com/top"),
                listOf(mapOf("rawUrl" to "https://example.com/nested")),
            ),
        )
    }

    @Test
    fun `内嵌里的非链接值被忽略`() {
        assertNull(
            HookExtraUrl.pickUrl(
                mapOf("title" to "GitHub"),
                listOf(mapOf("desc" to "GitHub - hosizoraru/KeiOS", "empty" to "")),
            ),
        )
    }

    @Test
    fun `内嵌一层里没有链接就继续看下一个`() {
        assertEquals(
            "https://example.com/second",
            HookExtraUrl.pickUrl(
                mapOf("title" to "GitHub"),
                listOf(mapOf("desc" to "无链接"), mapOf("url" to "https://example.com/second")),
            ),
        )
    }
}
