package io.github.hypercopy.ui.pages.rules

import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleTarget
import io.github.hypercopy.data.rules.RuleTargetType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 编辑规则保存时，编辑器里没有入口的字段必须原样带回去。
 *
 * 它们是当场 `RuleConfig(...)` 新建的，构造默认值里 `enabled = true`、`createdAt = now`：
 * 改个名字就把一条停用规则悄悄启用；同时创建时间被刷成「刚才」，而重复项清理按创建时间留最早的那条，
 * 用户刚改好的那条反倒成了多余项。两件事界面上都没有任何提示。
 */
class RuleEditorPreservedFieldsTest {

    private fun rule(
        id: String = "r1",
        enabled: Boolean = true,
        createdAt: Long = 1_700_000_000_000L,
        name: String = "淘宝短链",
    ) = RuleConfig(
        id = id,
        name = name,
        matchRegex = "e\\.cn/.+",
        parameterRegex = "",
        target = RuleTarget(type = RuleTargetType.Url, template = "\${input}", packageName = "com.taobao.taobao"),
        enabled = enabled,
        createdAt = createdAt,
    )

    @Test
    fun `编辑一条已停用的规则 保存后仍然是停用`() {
        val original = rule(enabled = false)
        val edited = rule(enabled = true, name = "淘宝短链（改名）")
        val saved = edited.withPreservedAuditFields(original)
        assertFalse("改个名字不该把规则重新启用", saved.enabled)
        assertEquals("淘宝短链（改名）", saved.name)
    }

    @Test
    fun `编辑不改变创建时间`() {
        val original = rule(createdAt = 1_500_000_000_000L)
        val edited = rule(createdAt = 1_900_000_000_000L)
        assertEquals(1_500_000_000_000L, edited.withPreservedAuditFields(original).createdAt)
    }

    @Test
    fun `新建规则不受影响 用构造出来的值`() {
        val fresh = rule(enabled = true, createdAt = 1_900_000_000_000L)
        val saved = fresh.withPreservedAuditFields(null)
        assertTrue(saved.enabled)
        assertEquals(1_900_000_000_000L, saved.createdAt)
    }

    @Test
    fun `其它字段照旧取编辑器里的值`() {
        val original = rule(enabled = false)
        val edited = rule(name = "新名字").copy(matchRegex = "tb\\.cn/.+")
        val saved = edited.withPreservedAuditFields(original)
        assertEquals("tb\\.cn/.+", saved.matchRegex)
        assertEquals("新名字", saved.name)
        assertEquals(original.id, saved.id)
    }
}
