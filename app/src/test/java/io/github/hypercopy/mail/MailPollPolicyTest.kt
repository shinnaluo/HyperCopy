package io.github.hypercopy.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 轮询退避策略。
 *
 * 这里的数字直接决定耗电：白天太勤等于每小时拨四次 TLS，夜里不降频就是整夜在唤醒设备。
 * 每个边界都跑一遍，避免改常量时把「刚配好就退成半小时」这种坑放回去。
 */
class MailPollPolicyTest {

    private fun minutes(millis: Long) = millis / 60_000L

    @Test
    fun nightWindowCoversLateEveningAndEarlyMorning() {
        assertTrue(MailPollPolicy.isNight(23))
        assertTrue(MailPollPolicy.isNight(0))
        assertTrue(MailPollPolicy.isNight(6))
        assertFalse(MailPollPolicy.isNight(7))
        assertFalse(MailPollPolicy.isNight(22))
    }

    @Test
    fun dayTimerStartsAtFifteenMinutesAndStretches() {
        // 白天、没有空查记录：保持 v1.84 的节奏
        assertEquals(15L, minutes(MailPollPolicy.timerIntervalMillis(hour = 10, emptyStreak = 0)))
        // 还没到阈值，不许提前退避
        assertEquals(15L, minutes(MailPollPolicy.timerIntervalMillis(hour = 10, emptyStreak = 2)))
        assertEquals(30L, minutes(MailPollPolicy.timerIntervalMillis(hour = 10, emptyStreak = 3)))
        assertEquals(60L, minutes(MailPollPolicy.timerIntervalMillis(hour = 10, emptyStreak = 4)))
        // 上限是 1 小时，不会无限翻倍
        assertEquals(60L, minutes(MailPollPolicy.timerIntervalMillis(hour = 10, emptyStreak = 12)))
    }

    @Test
    fun nightIntervalIsAtLeastAnHour() {
        assertEquals(60L, minutes(MailPollPolicy.timerIntervalMillis(hour = 2, emptyStreak = 0)))
        assertEquals(60L, minutes(MailPollPolicy.timerIntervalMillis(hour = 23, emptyStreak = 5)))
    }

    @Test
    fun opportunisticCooldownGrowsToCap() {
        assertEquals(2L, minutes(MailPollPolicy.opportunisticCooldownMillis(0)))
        assertEquals(2L, minutes(MailPollPolicy.opportunisticCooldownMillis(2)))
        assertEquals(4L, minutes(MailPollPolicy.opportunisticCooldownMillis(3)))
        assertEquals(8L, minutes(MailPollPolicy.opportunisticCooldownMillis(4)))
        assertEquals(15L, minutes(MailPollPolicy.opportunisticCooldownMillis(5)))
        assertEquals(15L, minutes(MailPollPolicy.opportunisticCooldownMillis(9)))
    }

    @Test
    fun streakResetsAsSoonAsMailArrives() {
        assertEquals(4, MailPollPolicy.nextStreak(previous = 3, hadMessages = false))
        assertEquals(0, MailPollPolicy.nextStreak(previous = 3, hadMessages = true))
        assertEquals(1, MailPollPolicy.nextStreak(previous = 0, hadMessages = false))
    }

    @Test
    fun streakDoesNotOverflowIntoNonsense() {
        // 长时间空转之后连击不该无限增长，否则以后改成浮点或移位会溢出
        assertEquals(30, MailPollPolicy.nextStreak(previous = 30, hadMessages = false))
    }

    @Test
    fun nextPollFollowsTheSameIntervalTheSchedulerUses() {
        val last = 1_700_000_000_000L
        assertEquals(
            last + MailPollPolicy.timerIntervalMillis(hour = 10, emptyStreak = 0),
            MailPollPolicy.nextPollAtMillis(last, hour = 10, emptyStreak = 0),
        )
        // 白天最勤是 15 分钟
        assertEquals(15L * 60_000L, MailPollPolicy.nextPollAtMillis(last, hour = 10, emptyStreak = 0)!! - last)
        // 夜里整点一次
        assertEquals(60L * 60_000L, MailPollPolicy.nextPollAtMillis(last, hour = 2, emptyStreak = 0)!! - last)
        // 空查攒多了退到上限，也不会超过一小时
        assertEquals(60L * 60_000L, MailPollPolicy.nextPollAtMillis(last, hour = 10, emptyStreak = 12)!! - last)
    }

    @Test
    fun nextPollIsUnknownBeforeTheFirstRun() {
        assertNull(MailPollPolicy.nextPollAtMillis(0L, hour = 10, emptyStreak = 0))
    }

    @Test
    fun urgentPollingOnlyDebouncesForHalfAMinute() {
        // 邮箱 App 弹了新邮件要立刻查：防抖必须明显短于亮屏冷却的起点，否则等于又加了一道冷却
        assertTrue(MailPollPolicy.URGENT_DEBOUNCE_MILLIS < MailPollPolicy.OPPORTUNISTIC_BASE_MILLIS)
        assertEquals(30_000L, MailPollPolicy.URGENT_DEBOUNCE_MILLIS)
        // 同一条通知连弹几次也不会把 IMAP 连打十几遍
        assertTrue(MailPollPolicy.URGENT_DEBOUNCE_MILLIS >= 15_000L)
    }
}
