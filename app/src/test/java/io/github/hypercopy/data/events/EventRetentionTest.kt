package io.github.hypercopy.data.events

import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 记录保留期的单测。这一层只操作列表，不碰文件也不碰 Context，所以能在纯 JVM 单测里跑。
 */
class EventRetentionTest {

    private val now = 1_700_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun event(at: Long, code: String? = null) = EventEntry(
        at = at,
        kind = if (code == null) EventKind.Matched else EventKind.SmsCode,
        detail = "测试",
        code = code,
    )

    @Test
    fun recordWithinThreeDaysIsKept() {
        val fresh = event(now - day)
        assertEquals(listOf(fresh), retainWithinWindow(listOf(fresh), now))
    }

    @Test
    fun recordOlderThanThreeDaysIsDropped() {
        val stale = event(now - 4 * day)
        assertEquals(emptyList<EventEntry>(), retainWithinWindow(listOf(stale), now))
    }

    @Test
    fun boundaryOfThreeDaysIsStillKept() {
        val edge = event(now - 3 * day)
        assertEquals(listOf(edge), retainWithinWindow(listOf(edge), now))
    }

    @Test
    fun futureTimestampIsKept() {
        val future = event(now + 60_000)
        assertEquals(listOf(future), retainWithinWindow(listOf(future), now))
    }

    @Test
    fun mixedListKeepsOnlyFresh() {
        val fresh = event(now - 1_000)
        val stale = event(now - 5 * day)
        val sms = event(now - 1_000, code = "123456")
        assertEquals(listOf(fresh, sms), retainWithinWindow(listOf(fresh, stale, sms), now))
    }

    @Test
    fun countLimitDropsTheOldestFirst() {
        // 列表约定 index 0 是最新的：超量时应该砍尾部的旧记录
        val newestFirst = (0 until 105).map { event(now - it * 1_000L) }
        val kept = trimToLimits(newestFirst, maxEntries = 100, maxSmsCodes = 30)
        assertEquals(100, kept.size)
        assertEquals(newestFirst.first(), kept.first())
        assertEquals(newestFirst[99], kept.last())
    }

    @Test
    fun smsCodesSurviveEvenWhenTheyAreTheOldest() {
        // 100 条跳转记录更新，10 条验证码更旧：验证码不能被「先删最旧的」挤掉。
        // 名额是按组算的（跳转 100 / 验证码 30），所以两边都在额度内时一条都不该被裁
        val mixed = (0 until 100).map { event(now - it * 1_000L) } +
            (0 until 10).map { event(now - (1_000 + it) * 1_000L, code = "12345$it") }
        val kept = trimToLimits(mixed, maxEntries = 100, maxSmsCodes = 30)
        assertEquals(110, kept.size)
        assertEquals(100, kept.count { it.kind == EventKind.Matched })
        assertEquals(10, kept.count { it.kind == EventKind.SmsCode })
    }

    @Test
    fun smsCapDropsTheOldestCodes() {
        val codes = (0 until 40).map { event(now - it * 1_000L, code = "00000$it") }
        val kept = trimToLimits(codes, maxEntries = 100, maxSmsCodes = 30)
        assertEquals(30, kept.size)
        assertEquals(codes.first(), kept.first())
    }

    @Test
    fun nothingToTrimReturnsSameList() {
        val list = listOf(event(now), event(now - 1_000))
        assertSame(list, trimToLimits(list, maxEntries = 100, maxSmsCodes = 30))
    }

    @Test
    fun trimKeepsListLengthInsideBothLimits() {
        val entries = (0 until 140).map { index ->
            if (index % 3 == 0) event(now - index * 1_000L, code = "9000$index") else event(now - index * 1_000L)
        }
        val kept = trimToLimits(entries, maxEntries = 100, maxSmsCodes = 30)
        // 各组各守自己的额度：跳转 ≤100、验证码 ≤30，总数是两者之和而不是 100
        assertTrue(kept.count { it.kind != EventKind.SmsCode } <= 100)
        assertTrue(kept.count { it.kind == EventKind.SmsCode } <= 30)
    }
}
