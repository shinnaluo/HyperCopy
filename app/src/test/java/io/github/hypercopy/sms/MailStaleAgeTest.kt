package io.github.hypercopy.sms

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 「过期 N 封」那句说明的时长换算。
 *
 * 这句是用户判断「到底晚了多久」的唯一依据，算错就会把 3 小时写成 180 分钟。
 */
class MailStaleAgeTest {

    @Test
    fun underOneMinute() {
        assertEquals("不到 1 分钟", formatAge(1_000))
        assertEquals("不到 1 分钟", formatAge(59_000))
        // 时间未知（0）或未来时间（时钟不准）也不该算出负数
        assertEquals("不到 1 分钟", formatAge(0))
        assertEquals("不到 1 分钟", formatAge(-5_000))
    }

    @Test
    fun minutesUnderAnHour() {
        assertEquals("1 分钟", formatAge(60_000))
        assertEquals("42 分钟", formatAge(42 * 60_000L))
        assertEquals("59 分钟", formatAge(59 * 60_000L + 59_000))
    }

    @Test
    fun hoursUnderADay() {
        assertEquals("1 小时", formatAge(60 * 60_000L))
        assertEquals("3 小时", formatAge(3 * 60 * 60_000L))
        assertEquals("23 小时", formatAge(23 * 60 * 60_000L + 30 * 60_000L))
    }

    @Test
    fun daysBeyond() {
        assertEquals("1 天", formatAge(24 * 60 * 60_000L))
        assertEquals("2 天", formatAge(2 * 24 * 60 * 60_000L + 5 * 60_000L))
    }
}