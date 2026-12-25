package io.github.hypercopy.link

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「点链接拦截」的按应用排除项。
 *
 * 这段跑在 system_server 里、每条 startActivity 都要过一遍，判错的表现是「该放行的被接走了」
 * 或者「该接的放行了」，所以输入形态单独钉：域名后缀、路径子串、中文关键词、坏数据。
 */
class LinkInterceptExclusionsTest {

    @Test
    fun `域名按后缀匹配_子域名一起排`() {
        assertTrue(LinkInterceptExclusions.matches(listOf("115.com"), "https://115.com/s/abc"))
        assertTrue(LinkInterceptExclusions.matches(listOf("115.com"), "https://www.115.com/s/abc"))
        assertTrue(LinkInterceptExclusions.matches(listOf("115.com"), "https://pan.115.com/s/abc"))
    }

    @Test
    fun `不像域名的后缀不算命中`() {
        assertFalse(LinkInterceptExclusions.matches(listOf("115.com"), "https://not115.com/s/abc"))
        assertFalse(LinkInterceptExclusions.matches(listOf("115.com"), "https://115.com.cn/s/abc"))
    }

    @Test
    fun `带路径的按子串比`() {
        assertTrue(LinkInterceptExclusions.matches(listOf("115.com/s"), "https://www.115.com/s/abc"))
        assertFalse(LinkInterceptExclusions.matches(listOf("115.com/s"), "https://www.115.com/u/abc"))
    }

    @Test
    fun `中文关键词按包含比_大小写不敏感`() {
        assertTrue(LinkInterceptExclusions.matches(listOf("访问码"), "https://example.com/访问码/abc"))
        assertTrue(LinkInterceptExclusions.matches(listOf("ITEM"), "https://example.com/item/1"))
    }

    @Test
    fun `域名前面的点会被忽略`() {
        assertTrue(LinkInterceptExclusions.matches(listOf(".115.com"), "https://www.115.com/s/abc"))
    }

    @Test
    fun `只认名单里那个应用`() {
        val exclusions = mapOf("com.tencent.mm" to listOf("115.com"))
        assertTrue(LinkInterceptExclusions.excludedFor(exclusions, "com.tencent.mm", "https://115.com/s/a"))
        assertFalse(LinkInterceptExclusions.excludedFor(exclusions, "com.tencent.mobileqq", "https://115.com/s/a"))
        assertFalse(LinkInterceptExclusions.excludedFor(exclusions, null, "https://115.com/s/a"))
        assertFalse(LinkInterceptExclusions.excludedFor(exclusions, "com.tencent.mm", null))
    }

    @Test
    fun `空输入一律不排除`() {
        assertFalse(LinkInterceptExclusions.matches(emptyList(), "https://115.com/s/a"))
        assertFalse(LinkInterceptExclusions.matches(listOf("115.com"), ""))
        assertFalse(LinkInterceptExclusions.matches(listOf(""), "https://115.com/s/a"))
    }

    @Test
    fun `一行多条按常见分隔符拆开`() {
        assertEquals(
            listOf("115.com", "访问码", "pan.baidu.com"),
            LinkInterceptExclusions.parse("115.com，访问码\n pan.baidu.com 115.com"),
        )
    }

    @Test
    fun `格式化回去是一行一条`() {
        assertEquals("115.com\n访问码", LinkInterceptExclusions.format(listOf("115.com", "访问码")))
    }

    @Test
    fun `广播打包与还原是同一份`() {
        val source = linkedMapOf("com.tencent.mm" to listOf("115.com", "访问码"))
        val lines = LinkInterceptExclusions.flatten(source)
        assertEquals(2, lines.size)
        assertEquals(source, LinkInterceptExclusions.inflate(lines))
    }

    @Test
    fun `坏行不会拖垮整份配置`() {
        val inflated = LinkInterceptExclusions.inflate(
            listOf(
                "com.tencent.mm\u001f115.com",
                "没有分隔符的一行",
                "\u001f只有规则",
                "com.tencent.mobileqq\u001f",
            ),
        )
        assertEquals(mapOf("com.tencent.mm" to listOf("115.com")), inflated)
        assertEquals(emptyMap<String, List<String>>(), LinkInterceptExclusions.inflate(null))
    }
}
