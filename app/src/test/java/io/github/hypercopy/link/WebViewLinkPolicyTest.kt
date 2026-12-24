package io.github.hypercopy.link

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 截与不截的边界：分享域名要认（含子域），普通网页一律放行。
 */
class WebViewLinkPolicyTest {

    @Test
    fun `分享短链被接管`() {
        assertTrue(WebViewLinkPolicy.shouldTakeOver("https://v.douyin.com/abc123/"))
        assertTrue(WebViewLinkPolicy.shouldTakeOver("https://b23.tv/BV1xx411c7mD"))
        assertTrue(WebViewLinkPolicy.shouldTakeOver("https://xhslink.com/a/xyz"))
        assertTrue(WebViewLinkPolicy.shouldTakeOver("https://m.tb.cn/h.5abc"))
    }

    @Test
    fun `子域也算命中`() {
        assertTrue(WebViewLinkPolicy.shouldTakeOver("https://item.taobao.com/item.htm?id=1"))
        assertTrue(WebViewLinkPolicy.shouldTakeOver("https://實例.pan.baidu.com/s/1abc".replace("實例", "pan")))
    }

    @Test
    fun `普通网页不接管`() {
        assertFalse(WebViewLinkPolicy.shouldTakeOver("https://www.baidu.com/s?wd=1"))
        assertFalse(WebViewLinkPolicy.shouldTakeOver("https://news.qq.com/a/20260101"))
        assertFalse(WebViewLinkPolicy.shouldTakeOver("https://www.gov.cn/"))
    }

    @Test
    fun `非网页协议不接管`() {
        assertFalse(WebViewLinkPolicy.shouldTakeOver("weixin://dl/business"))
        assertFalse(WebViewLinkPolicy.shouldTakeOver("javascript:void(0)"))
        assertFalse(WebViewLinkPolicy.shouldTakeOver(null))
        assertFalse(WebViewLinkPolicy.shouldTakeOver(""))
    }

    @Test
    fun `伪造后缀不算命中`() {
        assertFalse(WebViewLinkPolicy.shouldTakeOver("https://v.douyin.com.evil.com/x"))
        assertFalse(WebViewLinkPolicy.shouldTakeOver("https://notdouyin.com/x"))
    }

    @Test
    fun `带账号端口与查询串也能取到主机`() {
        assertTrue(WebViewLinkPolicy.shouldTakeOver("https://user@v.douyin.com:443/abc?x=1#f"))
        assertTrue(WebViewLinkPolicy.shouldTakeOver("http://b23.tv/abc?share=1"))
    }

    @Test
    fun `超长网址直接放行`() {
        val long = "https://v.douyin.com/" + "a".repeat(5000)
        assertFalse(WebViewLinkPolicy.shouldTakeOver(long))
    }
}
