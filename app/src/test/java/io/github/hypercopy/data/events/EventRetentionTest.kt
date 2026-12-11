package io.github.hypercopy.data.events

import org.junit.Assert.assertEquals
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
}