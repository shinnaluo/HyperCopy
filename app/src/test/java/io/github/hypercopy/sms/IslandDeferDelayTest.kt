package io.github.hypercopy.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 验证码岛等跳转岛让位的时长。
 *
 * 这里最要紧的一条是「上限要比最长占用大」：跳转岛带候选时会占满 13 秒，而排的延时
 * 要在剩余时间上加 250ms 余量。上限如果正好 13 秒，延时就必然被截到 13 秒、提前醒来，
 * 一看焦点位还在占着就退化成普通通知——验证码岛永远弹不出来。
 */
class IslandDeferDelayTest {

    private val guard = 250L
    private val max = 20_000L

    @Test
    fun waitsForTheJumpIslandPlusGuard() {
        assertEquals(5_250L, islandDeferDelay(5_000, guard, max))
    }

    @Test
    fun fullLengthJumpIslandStillGetsItsGuard() {
        // 13 秒是跳转岛的上限（大岛 8 + 小岛 5）；延时必须是 13.25 秒，不能等于 13 秒
        val delay = islandDeferDelay(13_000, guard, max)
        assertEquals(13_250L, delay)
        assertTrue("上限必须大于最长占用+余量，否则永远提前醒", delay < max)
    }

    @Test
    fun absurdRemainingIsCapped() {
        assertEquals(max, islandDeferDelay(60_000, guard, max))
    }

    @Test
    fun negativeOrZeroRemainingStillUsesGuard() {
        assertEquals(guard, islandDeferDelay(0, guard, max))
        assertEquals(guard, islandDeferDelay(-1_000, guard, max))
    }
}
