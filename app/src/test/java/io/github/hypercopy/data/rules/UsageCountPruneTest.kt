package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 删规则之后计数表的收口口径。
 *
 * 计数只按 id 累加，规则删掉后那个 id 不会自己从表里消失：攒上几轮「清空后重导」，
 * 诊断页的「历史命中」里就会混进一批已经不存在的规则。
 */
class UsageCountPruneTest {

    @Test
    fun keepsOnlyRulesThatStillExist() {
        val counts = mapOf("a" to 3, "b" to 0, "gone" to 9)
        assertEquals(mapOf("a" to 3, "b" to 0), pruneUsageCounts(counts, setOf("a", "b")))
    }

    @Test
    fun emptyKeepSetClearsEverything() {
        val counts = mapOf("a" to 3, "b" to 1)
        assertTrue(pruneUsageCounts(counts, emptySet()).isEmpty())
    }

    @Test
    fun keepsNumbersUntouched() {
        // 清理只删键，不能顺手改次数，否则「按使用频率排序」的次序会自己漂
        val counts = mapOf("a" to 41, "b" to 2)
        assertEquals(counts, pruneUsageCounts(counts, setOf("a", "b")))
    }
}
