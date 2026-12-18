package io.github.hypercopy.hook

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 富文本兜底：只有 HTML 的剪贴板，转发前要先抠出那条链接。
 *
 * 修的是一个真会跳错页的场景——微信/浏览器复制带格式的内容时，HTML 开头就是
 * `<html xmlns="http://www.w3.org/1999/xhtml">`，App 侧取「第一个 http(s) 链接」
 * 会取到这个命名空间，于是点下去打开一个不存在的站点。
 */
class HookHtmlLinkTest {

    @Test
    fun `取 href 而不是 xml 命名空间`() {
        val html = "<html xmlns=\"http://www.w3.org/1999/xhtml\"><body>" +
            "<a href=\"https://item.taobao.com/item.htm?id=42\">好物分享</a></body></html>"
        assertEquals("https://item.taobao.com/item.htm?id=42", HookHtmlLink.firstWebUrl(html))
    }

    @Test
    fun `href 里的转义要还原`() {
        val html = "<p>x</p><a href=\"https://a.example.com/p?x=1&amp;y=2\">链接</a>"
        assertEquals("https://a.example.com/p?x=1&y=2", HookHtmlLink.firstWebUrl(html))
    }

    @Test
    fun `没有 href 时退回全文第一个网页链接`() {
        val html = "<html xmlns=\"http://www.w3.org/1999/xhtml\"><body>" +
            "<p>https://m.tb.cn/h5Gk9QpLzA2。</p></body></html>"
        assertEquals("https://m.tb.cn/h5Gk9QpLzA2", HookHtmlLink.firstWebUrl(html))
    }

    @Test
    fun `只有命名空间没有真链接时返回 null`() {
        val html = "<html xmlns=\"http://www.w3.org/1999/xhtml\"><body>一段加粗的话</body></html>"
        assertNull(HookHtmlLink.firstWebUrl(html))
    }

    @Test
    fun `空输入不炸`() {
        assertNull(HookHtmlLink.firstWebUrl(null))
        assertNull(HookHtmlLink.firstWebUrl(""))
    }
}
