package io.github.hypercopy.clipboard.jump

import io.github.hypercopy.data.history.JumpResult
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 跳转记录的「结果 / 理由」必须和真实情况一致。
 *
 * 这条以前是内联在 recordJump 里的 when，最容易出的错是「跳成功了却记成失败」——
 * Shizuku 那条路要等目标应用上前台才回调，结果读得太早就会拿到 false。
 */
class JumpOutcomeTest {

    @Test
    fun launchedJumpIsRecordedAsOk() {
        val outcome = jumpOutcome(launched = true, openAppOnly = false)
        assertEquals(JumpResult.OK, outcome.result)
        assertEquals("", outcome.reason)
    }

    @Test
    fun failedLaunchCarriesTheReason() {
        val outcome = jumpOutcome(launched = false, openAppOnly = false)
        assertEquals(JumpResult.FAILED, outcome.result)
        assertEquals(JumpResult.REASON_LAUNCH_FAILED, outcome.reason)
    }

    @Test
    fun openAppOnlyWinsOverLaunched() {
        // 目标 App 不认这类链接：哪怕 App 被拉起来了，也不算跳成
        val outcome = jumpOutcome(launched = true, openAppOnly = true)
        assertEquals(JumpResult.OPEN_APP_ONLY, outcome.result)
        assertEquals(JumpResult.REASON_TARGET_REJECTS, outcome.reason)
    }
}
