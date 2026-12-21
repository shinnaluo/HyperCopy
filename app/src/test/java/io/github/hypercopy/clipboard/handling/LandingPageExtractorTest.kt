package io.github.hypercopy.clipboard.handling

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 落地页解析：短链服务返回 200 中间页时，真地址藏在 meta refresh / window.location 里。
 *
 * 这里只测纯函数（不联网）。真实链路是 [OneRedirectResolver] 拿到 HTML 后调它。
 */
class LandingPageExtractorTest {
    @Test
    fun metaRefreshWinsOverScripts() {
        val html = """
            <html><head>
            <script src="https://res.example.com/stat.js"></script>
            <meta http-equiv="refresh" content="0;url=https://pan.quark.cn/s/abc?pwd=1234">
            </head><body>正在跳转…</body></html>
        """.trimIndent()

        assertEquals("https://pan.quark.cn/s/abc?pwd=1234", LandingPageExtractor.extract(html))
    }

    @Test
    fun metaRefreshSurvivesHtmlEntityEscaping() {
        // 真地址里的 & 在 HTML 里通常是 &amp;，不还原会把参数吃进路径
        val html = """<meta content="0; url=https://a.example/x?a=1&amp;b=2" http-equiv="refresh">"""
        assertEquals("https://a.example/x?a=1&b=2", LandingPageExtractor.extract(html))
    }

    @Test
    fun windowLocationAssignmentIsRecognized() {
        val html = """<script>window.location.href = "https://item.taobao.com/item.htm?id=42";</script>"""
        assertEquals("https://item.taobao.com/item.htm?id=42", LandingPageExtractor.extract(html))
    }

    @Test
    fun locationReplaceIsRecognized() {
        val html = """<script>location.replace('https:\/\/pan.baidu.com\/s\/1xyz')</script>"""
        // JSON 转义出来的 \/ 要还原成 /
        assertEquals("https://pan.baidu.com/s/1xyz", LandingPageExtractor.extract(html))
    }

    @Test
    fun scriptSrcIsNotTreatedAsJumpTarget() {
        // 老实现里连 <script src> 都收，结果解析出 CDN 地址；现在只认跳转写法
        val html = """<html><head><script src="https://res.example.com/app.js"></script></head></html>"""
        assertNull(LandingPageExtractor.extract(html))
    }

    @Test
    fun unicodeEscapedAmpersandIsRestored() {
        val html = """<script>window.location = "https://a.example/p?x=1\u0026y=2"</script>"""
        assertEquals("https://a.example/p?x=1&y=2", LandingPageExtractor.extract(html))
    }

    @Test
    fun javascriptSchemeIsRejected() {
        val html = """<script>location.href = "javascript:void(0)"</script>"""
        assertNull(LandingPageExtractor.extract(html))
    }

    @Test
    fun plainPageWithoutJumpReturnsNull() {
        assertNull(LandingPageExtractor.extract("<html><body>分享的文件已被删除</body></html>"))
        assertNull(LandingPageExtractor.extract(""))
    }

    @Test
    fun protocolRelativeUrlGetsHttps() {
        val html = """<script>window.location = "//a.example/path"</script>"""
        assertEquals("https://a.example/path", LandingPageExtractor.extract(html))
    }
}
