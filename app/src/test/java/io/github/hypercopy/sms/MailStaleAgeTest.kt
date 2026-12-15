package io.github.hypercopy.sms

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 「过期 N 封」那句说明的时长换算。
 *
 * 这句是用户判断「到底晚了多久」的唯一依据，算错就会把 3 小时写成 180 分钟。
 * 单位文案已挪进 strings.xml（英文界面不会再冒出中文），这里断言的是分档与数值。
 */
class MailStaleAgeTest {

    @Test
    fun underOneMinute() {
        assertEquals(AgeBucket.JustNow, ageParts(1_000).bucket)
        assertEquals(AgeBucket.JustNow, ageParts(59_000).bucket)
        // 时间未知（0）或未来时间（时钟不准）也不该算出负数
        assertEquals(AgeBucket.JustNow, ageParts(0).bucket)
        assertEquals(AgeBucket.JustNow, ageParts(-5_000).bucket)
    }

    @Test
    fun minutesUnderAnHour() {
        assertEquals(AgeParts(AgeBucket.Minutes, 1), ageParts(60_000))
        assertEquals(AgeParts(AgeBucket.Minutes, 42), ageParts(42 * 60_000L))
        // 59 分 59 秒仍算分钟档，进位到 60 分钟才换小时
        assertEquals(AgeParts(AgeBucket.Minutes, 59), ageParts(59 * 60_000L + 59_000))
    }

    @Test
    fun hoursUnderADay() {
        assertEquals(AgeParts(AgeBucket.Hours, 1), ageParts(60 * 60_000L))
        assertEquals(AgeParts(AgeBucket.Hours, 3), ageParts(3 * 60 * 60_000L))
        assertEquals(AgeParts(AgeBucket.Hours, 23), ageParts(23 * 60 * 60_000L + 30 * 60_000L))
    }

    @Test
    fun daysBeyond() {
        assertEquals(AgeParts(AgeBucket.Days, 1), ageParts(24 * 60 * 60_000L))
        assertEquals(AgeParts(AgeBucket.Days, 2), ageParts(2 * 24 * 60 * 60_000L + 5 * 60_000L))
    }
}