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

    /**
     * 设置里那个分身被删了之后：下拉框显示「自动」，跳转那两条路也得按自动走。
     *
     * 以前两处都直接拿读到的旧用户号去过滤，界面说自动、实际只认主用户——分身按钮和
     * 候选页的分身行一起消失，用户只看到「开了检测却选不到分身」。
     */
    @Test
    fun staleConfiguredUserFallsBackToAuto() {
        val users = setOf(0, 999)
        // 10 曾经是个分身，现在没了；回头再配了别的分身不影响这条遗留值
        assertEquals(AUTO, effectiveConfiguredUserId(10, users, AUTO))
        assertEquals(AUTO, effectiveConfiguredUserId(999, setOf(0), AUTO))
    }

    @Test
    fun validConfiguredUserAndMainUserAreKept() {
        val users = setOf(0, 999)
        assertEquals(999, effectiveConfiguredUserId(999, users, AUTO))
        // 0 是主用户，永远存在，不能因为用户表里查不到就被当成「没设置」
        assertEquals(0, effectiveConfiguredUserId(0, emptySet(), AUTO))
        assertEquals(AUTO, effectiveConfiguredUserId(AUTO, users, AUTO))
    }

    @Test
    fun bothJumpPathsValidateTheConfiguredUser() {
        val source = java.io.File(
            "src/main/java/io/github/hypercopy/clipboard/jump/PendingJumpCoordinator.kt",
        ).takeIf { it.exists() }?.readText()
            ?: java.io.File("app/src/main/java/io/github/hypercopy/clipboard/jump/PendingJumpCoordinator.kt").readText()
        assertEquals(
            "读设置的三处调用点都在（岛上按钮、候选页分身行、启动那条）",
            3,
            Regex("""readClonedAppUserId\(\)""").findAll(source).count(),
        )
        assertEquals(
            "筛用户的两条路都要过 effectiveConfiguredUserId（函数定义那行不算）",
            2,
            Regex(
                """= effectiveConfiguredUserId\(|^[ \t]+effectiveConfiguredUserId\($""",
                RegexOption.MULTILINE,
            ).findAll(source).count(),
        )
    }

    private companion object {
        const val AUTO = io.github.hypercopy.Config.CLONED_APP_USER_AUTO
    }
}
