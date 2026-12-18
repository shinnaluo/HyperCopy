package io.github.hypercopy.ui.pages.history

import io.github.hypercopy.data.history.JumpResult
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 记录页「重试」只在有意义的地方出现。
 *
 * 只给「启动了但没起来」（`failed` + `launch_failed`）那一种：当初拦下来的多半是后台启动
 * 限制，而从记录页点是在前台，同一个链接常常一次就成。目标应用压根不接这类链接的那种失败，
 * 再点一次结果一样，给按钮等于骗人；没有链接更没什么可重试的。
 */
class JumpRetryPolicyTest {

    @Test
    fun `启动失败且有链接 才给重试`() {
        assertTrue(
            shouldOfferRetry(
                result = JumpResult.FAILED,
                reason = JumpResult.REASON_LAUNCH_FAILED,
                link = "https://example.com/a",
            ),
        )
    }

    @Test
    fun `目标不接这类链接不给重试`() {
        assertFalse(
            shouldOfferRetry(
                result = JumpResult.FAILED,
                reason = JumpResult.REASON_TARGET_REJECTS,
                link = "https://example.com/a",
            ),
        )
    }

    @Test
    fun `跳成功了和不带原因的旧记录都不给重试`() {
        assertFalse(shouldOfferRetry(JumpResult.OK, "", "https://example.com/a"))
        // 老记录没有 result/reason 字段，按空串读出来
        assertFalse(shouldOfferRetry("", "", "https://example.com/a"))
    }

    @Test
    fun `没有链接不给重试`() {
        assertFalse(shouldOfferRetry(JumpResult.FAILED, JumpResult.REASON_LAUNCH_FAILED, ""))
        assertFalse(shouldOfferRetry(JumpResult.FAILED, JumpResult.REASON_LAUNCH_FAILED, "   "))
    }
}
