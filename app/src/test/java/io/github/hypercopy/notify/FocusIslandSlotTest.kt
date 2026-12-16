package io.github.hypercopy.notify

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 焦点位记账的最小验证：这里只保证「占多久、什么时候放」，具体时长由跳转侧决定。
 */
class FocusIslandSlotTest {

    @After
    fun tearDown() {
        FocusIslandSlot.reset()
    }

    @Test
    fun emptySlotReportsNoWait() {
        assertEquals(0L, FocusIslandSlot.jumpRemainingMillis())
    }

    @Test
    fun holdThenRelease() {
        FocusIslandSlot.holdJump(5_000)
        assertTrue(FocusIslandSlot.jumpRemainingMillis() > 0L)
        FocusIslandSlot.releaseJump()
        assertEquals(0L, FocusIslandSlot.jumpRemainingMillis())
    }

    @Test
    fun secondHoldExtendsButNeverShortens() {
        FocusIslandSlot.holdJump(8_000)
        val first = FocusIslandSlot.jumpRemainingMillis()
        // 收成小岛后又点开是「再加 5 秒」，不该把原来的窗口压短
        FocusIslandSlot.holdJump(5_000)
        assertTrue(FocusIslandSlot.jumpRemainingMillis() >= first)
    }

    @Test
    fun zeroDurationDoesNotBlock() {
        FocusIslandSlot.holdJump(0)
        assertEquals(0L, FocusIslandSlot.jumpRemainingMillis())
    }

    @Test
    fun remainingNeverExceedsTheRequestedHold() {
        // 墙钟怎么跳都不影响：占位刻度是单调时钟，剩余时间只会在登记的时长之内
        FocusIslandSlot.holdJump(13_000, now = 500_000)
        assertEquals(13_000L, FocusIslandSlot.jumpRemainingMillis(now = 500_000))
        assertEquals(3_000L, FocusIslandSlot.jumpRemainingMillis(now = 510_000))
        assertEquals(0L, FocusIslandSlot.jumpRemainingMillis(now = 600_000))
    }

    @Test
    fun remainingIsNeverNegative() {
        // 时钟跳到更早的时刻也不该得出负数，调用方会拿它当延时用
        FocusIslandSlot.holdJump(5_000, now = 100_000)
        assertEquals(5_000L, remainingOf(105_000, 100_000))
        assertEquals(0L, remainingOf(105_000, 200_000))
        assertEquals(0L, remainingOf(0, 200_000))
    }
}