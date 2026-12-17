package io.github.hypercopy.ui.pages.home

import io.github.hypercopy.Config
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「邮箱授权失效」该不该在首页露面。
 *
 * 这条失败原来只靠一条通知告知，而通知可能被关；主页这一步是唯一不依赖通知的出口，
 * 所以判定必须严：只在真的授权失败、且用户确实开着邮箱验证码时才报。
 */
class MailAuthReminderTest {

    @Test
    fun `开着邮箱验证码又授权失败时提醒`() {
        assertTrue(shouldShowMailAuthReminder(mailCodeEnabled = true, status = Config.MAIL_STATUS_AUTH))
    }

    @Test
    fun `没开邮箱验证码时哪怕残留失败状态也不提醒`() {
        assertFalse(shouldShowMailAuthReminder(mailCodeEnabled = false, status = Config.MAIL_STATUS_AUTH))
    }

    @Test
    fun `网络失败不占版面`() {
        // 下一轮会自动重试，状态也会自己回到 ok；摆一行只会让人以为要手动修
        assertFalse(
            shouldShowMailAuthReminder(mailCodeEnabled = true, status = Config.MAIL_STATUS_NETWORK),
        )
    }

    @Test
    fun `正常与未配置都不提醒`() {
        assertFalse(shouldShowMailAuthReminder(mailCodeEnabled = true, status = Config.MAIL_STATUS_OK))
        assertFalse(shouldShowMailAuthReminder(mailCodeEnabled = true, status = Config.MAIL_STATUS_NONE))
    }
}
