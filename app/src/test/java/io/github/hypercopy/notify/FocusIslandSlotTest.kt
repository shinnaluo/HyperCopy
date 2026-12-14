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
}