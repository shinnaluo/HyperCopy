package io.github.hypercopy.link

import org.junit.Assert.assertEquals
import org.junit.Test

/** 诊断页只显示主机名，这里钉住「哪些能被切出来、哪些会被丢掉」。 */
class LinkInterceptProbeTest {

    @Test
    fun keepsOnlyHost() {
        assertEquals("example.com", LinkInterceptProbe.hostOf("https://example.com/a/b?c=1"))
        assertEquals("example.com", LinkInterceptProbe.hostOf("http://example.com"))
    }

    @Test
    fun dropsPortAndCredentials() {
        assertEquals("example.com", LinkInterceptProbe.hostOf("https://example.com:8443/path"))
        // 链接里带 user:pass@ 时，主机名在 @ 之后
        assertEquals("example.com", LinkInterceptProbe.hostOf("https://user:pw@example.com/x"))
        assertEquals("example.com", LinkInterceptProbe.hostOf("https://user@example.com/x"))
    }

    @Test
    fun keepsQueryMarkedHost() {
        // 没有路径、只有查询串时，? 之后也不能混进主机名
        assertEquals("example.com", LinkInterceptProbe.hostOf("https://example.com?a=1"))
    }

    @Test
    fun emptyWithoutScheme() {
        assertEquals("", LinkInterceptProbe.hostOf(""))
        assertEquals("", LinkInterceptProbe.hostOf("example.com/a"))
        assertEquals("", LinkInterceptProbe.hostOf("tbopen://m.taobao.com/x"))
    }
}
