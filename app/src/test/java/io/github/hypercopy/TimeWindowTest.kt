package io.github.hypercopy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 时间窗口判定：全项目「多久之内算同一次」都靠它。 */
class TimeWindowTest {

    @Test
    fun insideWindowIsFresh() {
        assertTrue(withinWindow(now = 1_000, then = 0, windowMillis = 1_001))
    }

    @Test
    fun boundaryIsAlreadyExpired() {
        // 半开区间：刚好填满窗口就算过期，和「30 秒边界即过期」保持同一口径
        assertFalse(withinWindow(now = 1_000, then = 0, windowMillis = 1_000))
    }

    @Test
    fun timeGoingBackwardsIsNeverFresh() {
        // 用户把时间往回改、或单调时钟被重启打回 0：差值是负数，绝不能算「还在窗口内」
        assertFalse(withinWindow(now = 0, then = 1_000, windowMillis = 1_000))
        assertFalse(withinWindow(now = 500_000, then = 1_000_000, windowMillis = 60_000))
    }

    @Test
    fun zeroLengthWindowNeverFresh() {
        assertFalse(withinWindow(now = 10, then = 10, windowMillis = 0))
    }
}
