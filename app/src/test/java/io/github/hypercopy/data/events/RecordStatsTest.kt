package io.github.hypercopy.data.events

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 短信记录与统计口径的单测。
 *
 * 这一层全是纯函数（不碰文件、不碰 Context），能直接对着「今天」「7 天」这些边界写断言；
 * 页面上那几个数字就是从这里来的，算错了在页面上看不出来。
 */
class RecordStatsTest {

    private val now = 1_700_000_000_000L
    private val day = 24L * 60 * 60 * 1000

    private fun sms(at: Long) = EventEntry(at = at, kind = EventKind.Sms, detail = "正文", source = "尾号1234")

    private fun code(at: Long, value: String?) = EventEntry(
        at = at,
        kind = EventKind.SmsCode,
        detail = "来源",
        code = value,
    )

    private fun jump(at: Long) = EventEntry(at = at, kind = EventKind.Matched, detail = "命中")

    @Test
    fun smsIsKeptForSevenDays() {
        val fresh = sms(now - 6 * day)
        val stale = sms(now - 8 * day)
        assertEquals(listOf(fresh), retainWithinWindow(listOf(fresh, stale), now))
    }

    @Test
    fun codeStillExpiresAfterThreeDays() {
        val stale = code(now - 4 * day, "123456")
        assertEquals(emptyList<EventEntry>(), retainWithinWindow(listOf(stale), now))
    }

    @Test
    fun jumpEventStillExpiresAfterThreeDays() {
        val stale = jump(now - 4 * day)
        assertEquals(emptyList<EventEntry>(), retainWithinWindow(listOf(stale), now))
    }

    @Test
    fun smsHasItsOwnEnoughHeadroom() {
        // 200 条短信不该把跳转事件挤掉：两组名额分开算
        val mixed = (0 until 100).map { jump(now - it * 2_000L) } +
            (0 until 30).map { sms(now - it * 1_000L) }
        val kept = trimToLimits(mixed, maxEntries = 100, maxSmsCodes = 30)
        assertEquals(mixed.size, kept.size)
        assertEquals(100, kept.count { it.kind == EventKind.Matched })
        assertEquals(30, kept.count { it.kind == EventKind.Sms })
    }

    @Test
    fun smsLimitDropsTheOldestSms() {
        val list = (0 until 205).map { sms(now - it * 1_000L) }
        val kept = trimToLimits(list, maxEntries = 100, maxSmsCodes = 30)
        assertEquals(EventLogRepository.MAX_SMS_MESSAGES, kept.size)
        assertEquals(list.first(), kept.first())
    }

    @Test
    fun statsCountTodayAndWeekSeparately() {
        val dayStart = startOfDay(now)
        val entries = listOf(
            // 今天：两条码（一条已识别）、一条未识别、两条短信
            code(dayStart + 1_000, "111111"),
            code(dayStart + 2_000, "222222"),
            code(dayStart + 3_000, null),
            sms(dayStart + 4_000),
            sms(dayStart + 5_000),
            // 昨天：一条短信，只算近 7 天，不算今天
            sms(dayStart - 6 * 60 * 60 * 1000L),
            // 8 天前：超出短信保留期，两边都不算
            sms(dayStart - 8 * day),
        )
        val stats = summarizeRecords(entries, now)
        assertEquals(2, stats.codesToday)
        assertEquals(1, stats.codeMissesToday)
        assertEquals(2, stats.smsToday)
        assertEquals(3, stats.sms7d)
    }

    @Test
    fun dayBoundaryIsInclusiveOfMidnight() {
        val dayStart = startOfDay(now)
        val stats = summarizeRecords(listOf(code(dayStart, "999999")), now)
        assertEquals(1, stats.codesToday)
        assertTrue(startOfDay(dayStart) == dayStart)
    }
}
