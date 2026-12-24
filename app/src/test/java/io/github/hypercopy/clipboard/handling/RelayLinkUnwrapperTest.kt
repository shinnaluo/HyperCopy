package io.github.hypercopy.clipboard.handling

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 中转链解包：接口式跳转（服务器永远 200，真地址塞在参数里）在发起请求前先剥掉外壳。
 *
 * 只测纯函数，不联网。真实链路是 [OneRedirectResolver] 在跟跳之前调它。
 */
class RelayLinkUnwrapperTest {

    @Test
    fun percentEncodedUrlParamIsUnwrapped() {
        val wrapped = "https://link.example.com/jump?url=https%3A%2F%2Fitem.taobao.com%2Fitem.htm%3Fid%3D1"
        assertEquals("https://item.taobao.com/item.htm?id=1", RelayLinkUnwrapper.unwrap(wrapped))
    }

    @Test
    fun plainUrlParamIsUnwrapped() {
        val wrapped = "https://relay.example.com/go?redirect=https://www.bilibili.com/video/BV1xx"
        assertEquals("https://www.bilibili.com/video/BV1xx", RelayLinkUnwrapper.unwrap(wrapped))
    }

    @Test
    fun base64ParamIsUnwrapped() {
        // https://pan.quark.cn/s/abc 的 base64（含补位）
        val encoded = "aHR0cHM6Ly9wYW4ucXVhcmsuY24vcy9hYmM="
        val wrapped = "https://relay.example.com/go?target=$encoded"
        assertEquals("https://pan.quark.cn/s/abc", RelayLinkUnwrapper.unwrap(wrapped))
    }

    @Test
    fun urlSafeBase64IsUnwrapped() {
        val encoded = "aHR0cHM6Ly9leGFtcGxlLmNvbS9hP2I9MSZjPTI="
        val safe = encoded.replace('+', '-').replace('/', '_')
        assertEquals("https://example.com/a?b=1&c=2", RelayLinkUnwrapper.unwrap("https://r.example.com/x?u=$safe"))
    }

    @Test
    fun nestedWrappersArePeeledInOrder() {
        val inner = "https%3A%2F%2Fitem.jd.com%2F100.html"
        val middle = "https%3A%2F%2Frelay.example.com%2Fgo%3Furl%3D$inner"
        val outer = "https://outer.example.com/jump?url=$middle"
        assertEquals("https://item.jd.com/100.html", RelayLinkUnwrapper.unwrap(outer))
    }

    @Test
    fun unrelatedParamKeepsOriginal() {
        // 只认白名单参数名：`u=12345` 这种不是地址，不能拿来当目标
        val url = "https://shop.example.com/item?id=1&u=12345&to=2"
        assertEquals(url, RelayLinkUnwrapper.unwrap(url))
    }

    @Test
    fun paramValueThatIsNotUrlKeepsOriginal() {
        val url = "https://relay.example.com/go?url=hello"
        assertEquals(url, RelayLinkUnwrapper.unwrap(url))
    }

    @Test
    fun plainUrlWithoutQueryIsUntouched() {
        val url = "https://www.example.com/a/b?x=1"
        assertEquals(url, RelayLinkUnwrapper.unwrap(url))
    }

    @Test
    fun isWebUrlRejectsWhitespaceAndNonHttp() {
        assertTrue(RelayLinkUnwrapper.isWebUrl("https://a.com/x"))
        assertTrue(RelayLinkUnwrapper.isWebUrl("http://a.com"))
        assertFalse(RelayLinkUnwrapper.isWebUrl("ftp://a.com"))
        assertFalse(RelayLinkUnwrapper.isWebUrl("https://a.com/a b"))
        assertFalse(RelayLinkUnwrapper.isWebUrl(""))
    }
}
