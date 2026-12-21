package io.github.hypercopy.notice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 通知记录的四道闸：开关、自身、常驻/摘要、有没有文字。 */
class NoticeGateTest {

    private fun decide(
        enabled: Boolean = true,
        packageName: String = "com.tencent.mm",
        ongoing: Boolean = false,
        groupSummary: Boolean = false,
        hasText: Boolean = true,
    ) = NoticeGate.shouldRecord(
        enabled = enabled,
        packageName = packageName,
        ownPackage = "io.github.hypercopy",
        ongoing = ongoing,
        groupSummary = groupSummary,
        hasText = hasText,
    )

    @Test
    fun `开关打开时普通通知会记`() {
        assertTrue(decide())
    }

    @Test
    fun `开关关着一条都不记`() {
        assertFalse(decide(enabled = false))
    }

    @Test
    fun `自己的通知不记`() {
        assertFalse(decide(packageName = "io.github.hypercopy"))
    }

    @Test
    fun `常驻通知不记`() {
        assertFalse(decide(ongoing = true))
    }

    @Test
    fun `分组摘要不记`() {
        assertFalse(decide(groupSummary = true))
    }

    @Test
    fun `没有文字的通知不记`() {
        assertFalse(decide(hasText = false))
    }

    @Test
    fun `去重键区分包名和正文`() {
        assertEquals(
            NoticeGate.dedupKey("a", "t", "b"),
            NoticeGate.dedupKey("a", "t", "b"),
        )
        assertFalse(
            NoticeGate.dedupKey("a", "t", "b") == NoticeGate.dedupKey("b", "t", "b"),
        )
        assertFalse(
            NoticeGate.dedupKey("a", "t", "b") == NoticeGate.dedupKey("a", "t", "c"),
        )
    }

    @Test
    fun `窗口期内算重复，过期就不算`() {
        assertFalse(NoticeGate.isDuplicate(null, now = 100_000L, windowMillis = 60_000L))
        assertTrue(NoticeGate.isDuplicate(90_000L, now = 100_000L, windowMillis = 60_000L))
        assertFalse(NoticeGate.isDuplicate(10_000L, now = 100_000L, windowMillis = 60_000L))
    }

    @Test
    fun `时间被往回改时不算重复`() {
        // 用户改过系统时间，这条记录的「上次出现」反而在未来：不能当成重复丢掉
        assertFalse(NoticeGate.isDuplicate(200_000L, now = 100_000L, windowMillis = 60_000L))
    }

    @Test
    fun `刚好卡在窗口边界算重复`() {
        assertTrue(NoticeGate.isDuplicate(40_000L, now = 100_000L, windowMillis = 60_000L))
    }
}
