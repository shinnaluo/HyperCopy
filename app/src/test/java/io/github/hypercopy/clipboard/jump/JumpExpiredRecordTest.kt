package io.github.hypercopy.clipboard.jump

import io.github.hypercopy.data.history.JumpResult
import io.github.hypercopy.ui.pages.history.shouldOfferRetry
import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 岛到点收走后要留痕迹，并且能从这里再跳一次。
 *
 * 以前 `expire()` 只写一行日志：命中过、弹出来过、但用户没来得及点，整件事在记录页里
 * 一条都没有，用户回头只能觉得「复制了没反应」。
 */
class JumpExpiredRecordTest {

    private val path = "src/main/java/io/github/hypercopy/clipboard/jump/PendingJumpCoordinator.kt"

    private fun source(): String? = File(path).takeIf { it.exists() }?.readText()

    @Test
    fun `过期要落一条 expired 记录`() {
        val text = source() ?: return
        val expireBody = text.substringAfter("private fun expire(").substringBefore("private fun launch(")
        assertTrue("expire 里要记 JumpResult.EXPIRED", expireBody.contains("JumpResult.EXPIRED"))
        assertTrue("落库不能压在主线程", expireBody.contains("notificationHandler.post"))
        assertTrue("记录要带链接，才能重试", expireBody.contains("linkOf(jump)"))
    }

    @Test
    fun `expired 也给重试 其余仍按老规矩`() {
        assertTrue(shouldOfferRetry(JumpResult.EXPIRED, "", "https://example.com/a"))
        assertTrue(
            shouldOfferRetry(JumpResult.FAILED, JumpResult.REASON_LAUNCH_FAILED, "https://example.com/a"),
        )
        assertFalse(shouldOfferRetry(JumpResult.EXPIRED, "", ""))
        assertFalse(shouldOfferRetry(JumpResult.FAILED, JumpResult.REASON_TARGET_REJECTS, "https://example.com/a"))
    }

    @Test
    fun `expired 有中英文案`() {
        listOf(
            "src/main/res/values/strings.xml",
            "src/main/res/values-en/strings.xml",
        ).forEach { p ->
            val text = File(p).takeIf { it.exists() }?.readText() ?: return@forEach
            assertTrue("$p 缺 jump_result_expired", text.contains("jump_result_expired"))
        }
    }
}
