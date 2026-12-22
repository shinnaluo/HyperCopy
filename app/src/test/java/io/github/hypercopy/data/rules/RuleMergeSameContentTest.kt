package io.github.hypercopy.data.rules

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 云端重复下载同一条规则时的「内容没变」判定。
 *
 * `mergeRule` 在比较前会把 incoming 的 `updatedAt` 刷成当前时间，直接拿 data class 比对
 * 永远不相等，「本地已经一模一样」这一档从来没被走到：界面每次都报「已添加」，
 * 用户以为列表里会多出一条。[RuleTransfer.sameContent] 就是这份比较。
 */
class RuleMergeSameContentTest {

    private fun rule(
        id: String = "cloud_link_淘宝_com.taobao",
        name: String = "淘宝",
        enabled: Boolean = true,
        template: String = "https://a.example/{input}",
        matchRegex: String = "https?://a\\.example/.*",
        extractionRegexes: List<String> = listOf("([0-9a-z]+)"),
        updatedAt: Long = 1_700_000_000_000L,
    ) = RuleConfig(
        id = id,
        name = name,
        enabled = enabled,
        matchRegex = matchRegex,
        parameterRegex = extractionRegexes.firstOrNull().orEmpty(),
        extractionRegexes = extractionRegexes,
        target = RuleTarget(type = RuleTargetType.Url, template = template, packageName = "com.taobao"),
        createdAt = 0L,
        updatedAt = updatedAt,
    )

    @Test
    fun `只有 updatedAt 不同时算内容一致`() {
        val existing = rule(updatedAt = 1_700_000_000_000L)
        val incoming = rule(updatedAt = 1_700_000_999_999L)
        assertTrue(RuleTransfer.sameContent(incoming, existing))
    }

    @Test
    fun `来源不同导致 id 不同也算同一条`() {
        // 同一条规则从规则包导入是真 id，从云端下载是 cloud_ 前缀
        val existing = rule(id = "b6a1-imported")
        val incoming = rule(id = "cloud_link_淘宝_com.taobao")
        assertTrue(RuleTransfer.sameContent(incoming, existing))
    }

    @Test
    fun `模板变了就必须覆盖`() {
        val existing = rule()
        val incoming = rule(template = "https://b.example/{input}")
        assertFalse(RuleTransfer.sameContent(incoming, existing))
    }

    @Test
    fun `提取正则变了就必须覆盖`() {
        val existing = rule()
        val incoming = rule(extractionRegexes = listOf("([0-9]{6})"))
        assertFalse(RuleTransfer.sameContent(incoming, existing))
    }

    @Test
    fun `本地手动停用后再下载同内容不算改动`() {
        val existing = rule(enabled = false)
        val incoming = rule(enabled = true)
        // mergeRule 先对齐开关再比内容：内容没变就不该写盘、也不该让被关掉的规则复活
        val aligned = RuleTransfer.keepLocalEnabled(incoming, existing)
        assertFalse(aligned.enabled)
        assertTrue(RuleTransfer.sameContent(aligned, existing))
    }
}
