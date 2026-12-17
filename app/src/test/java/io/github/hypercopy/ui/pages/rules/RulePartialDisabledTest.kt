package io.github.hypercopy.ui.pages.rules

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 合并行（同一 App 多条规则）的「部分停用」判定。
 *
 * 这一行原来只看 `any { it.enabled }`：三条规则里两条早被停用，开关照旧是开、行上什么标记都没有，
 * 和三条全开长得一模一样，要展开才知道有两条不干活。
 */
class RulePartialDisabledTest {

    @Test
    fun `全开不标部分停用`() {
        assertFalse(isPartiallyDisabled(enabledCount = 3, total = 3))
    }

    @Test
    fun `全停不标部分停用 走已停用那一枚`() {
        assertFalse(isPartiallyDisabled(enabledCount = 0, total = 3))
    }

    @Test
    fun `部分停用要标出来`() {
        assertTrue(isPartiallyDisabled(enabledCount = 1, total = 3))
        assertTrue(isPartiallyDisabled(enabledCount = 2, total = 3))
    }

    @Test
    fun `单条规则永远不算部分停用`() {
        // 只有一条规则时，「部分」这个概念不成立：要么已停用、要么正常
        assertFalse(isPartiallyDisabled(enabledCount = 0, total = 1))
        assertFalse(isPartiallyDisabled(enabledCount = 1, total = 1))
    }

    @Test
    fun `空行不算`() {
        assertFalse(isPartiallyDisabled(enabledCount = 0, total = 0))
    }
}
