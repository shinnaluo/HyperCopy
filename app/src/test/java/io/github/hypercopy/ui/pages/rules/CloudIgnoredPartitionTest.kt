package io.github.hypercopy.ui.pages.rules

import io.github.hypercopy.data.rules.CloudRule
import org.junit.Assert.assertEquals
import org.junit.Test

/** 批量下载前的「删除名册」过滤：被删过的不再装回来，但也不能算失败。 */
class CloudIgnoredPartitionTest {

    private fun rule(fileName: String, folder: String = "link") = CloudRule(
        name = fileName,
        packageName = "com.example",
        fileName = "$fileName.json",
        folder = folder,
        downloadUrl = "https://example.com/$fileName.json",
        size = 1,
    )

    @Test
    fun `名册里的跳过并单数`() {
        val candidates = listOf(rule("a"), rule("b"), rule("c"))
        val (installable, ignored) = partitionIgnored(
            candidates,
            setOf("cloud_link_a", "cloud_link_c"),
        )
        assertEquals(listOf("b.json"), installable.map { it.fileName })
        assertEquals(2, ignored)
    }

    @Test
    fun `名册为空时原样返回`() {
        val candidates = listOf(rule("a"), rule("b"))
        val (installable, ignored) = partitionIgnored(candidates, emptySet())
        assertEquals(candidates, installable)
        assertEquals(0, ignored)
    }

    @Test
    fun `全被删过就是一条都不装`() {
        val (installable, ignored) = partitionIgnored(listOf(rule("a")), setOf("cloud_link_a"))
        assertEquals(0, installable.size)
        assertEquals(1, ignored)
    }

    @Test
    fun `短信包按自己的分类编号进名册`() {
        val (installable, ignored) = partitionIgnored(
            listOf(rule("pack", folder = "sms")),
            setOf("cloud_link_pack"),
        )
        // 分类前缀不同：链接分类的 id 不该把验证码包挡掉
        assertEquals(1, installable.size)
        assertEquals(0, ignored)
    }
}