package io.github.hypercopy.clipboard.jump

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 点岛上的按钮时，手上那条到底还算不算数。
 *
 * 以前这里是两个 if 依次判空、判 id 不等，两种情形都弹同一句「已过期」——
 * 现在拆成三态，「没待跳」和「点到被顶掉的旧岛」在日志里能分开查。
 */
class PendingStateTest {

    @Test
    fun emptyWhenNothingIsPending() {
        assertEquals(PendingState.Empty, pendingState(null, 7L))
    }

    @Test
    fun currentWhenIdsMatch() {
        assertEquals(PendingState.Current, pendingState(7L, 7L))
    }

    @Test
    fun staleWhenANewerJumpTookTheSlot() {
        assertEquals(PendingState.Stale, pendingState(8L, 7L))
    }

    @Test
    fun explicitUserWinsOverTheConfiguredOne() {
        // 岛上的「主用户」按钮显式给 0，不能被设置里的默认分身覆盖
        assertEquals(0, resolveLaunchUserId(0, 5))
        assertEquals(5, resolveLaunchUserId(5, 0))
    }

    @Test
    fun fallsBackToTheConfiguredUser() {
        assertEquals(5, resolveLaunchUserId(null, 5))
        assertNull(resolveLaunchUserId(null, null))
    }

    @Test
    fun choicesBelongToTheSameJump() {
        assertEquals(true, jumpChoicesMatch(7L, 7L))
    }

    @Test
    fun choicesOfANewerJumpAreNotShownToTheOldPage() {
        // 页面是给 id 7 开的，岛已经被 id 8 顶掉：别把 8 的候选摆上去
        assertEquals(false, jumpChoicesMatch(8L, 7L))
    }

    @Test
    fun pageWithoutAnIdStillSeesTheCurrentJump() {
        assertEquals(true, jumpChoicesMatch(8L, 0L))
        assertEquals(false, jumpChoicesMatch(null, 0L))
    }
}
