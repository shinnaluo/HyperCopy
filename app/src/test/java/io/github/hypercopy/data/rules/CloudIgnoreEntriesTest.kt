package io.github.hypercopy.data.rules

import io.github.hypercopy.data.rules.RuleCategory
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleTarget
import io.github.hypercopy.data.rules.RuleTargetType
import io.github.hypercopy.data.rules.cloudIgnoreEntries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 删除名册的取舍规则：只有云端下发的那些才需要记，自建规则删了就删了。 */
class CloudIgnoreEntriesTest {

    private fun rule(id: String, name: String) = RuleConfig(
        id = id,
        name = name,
        category = RuleCategory.Link,
        matchRegex = "https?://example\\.com/.*",
        parameterRegex = ".*",
        target = RuleTarget(type = RuleTargetType.Url, template = "https://example.com/{input}", packageName = "com.example"),
    )

    @Test
    fun `只记云端下发的规则`() {
        val entries = cloudIgnoreEntries(
            listOf(
                rule("cloud_link_115_share", "115分享链接"),
                rule("0f0c9c1e-1111-2222-3333-444455556666", "我自己写的"),
            ),
        )
        assertEquals(setOf("cloud_link_115_share"), entries.keys)
        assertEquals("115分享链接", entries["cloud_link_115_share"])
    }

    @Test
    fun `没有云规则时名册为空`() {
        assertTrue(cloudIgnoreEntries(listOf(rule("aaa", "自建"))).isEmpty())
        assertTrue(cloudIgnoreEntries(emptyList()).isEmpty())
    }

    @Test
    fun `同一条删两次不会出现两行`() {
        val entries = cloudIgnoreEntries(
            listOf(rule("cloud_text_sms", "短信词包"), rule("cloud_text_sms", "短信词包")),
        )
        assertEquals(1, entries.size)
    }
}