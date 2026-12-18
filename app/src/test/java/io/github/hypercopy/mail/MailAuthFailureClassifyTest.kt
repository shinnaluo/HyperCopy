package io.github.hypercopy.mail

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * IMAP 登录被拒时的两类失败怎么分。
 *
 * 以前 `LOGIN` 收到任何 `NO` 都算授权失败：首页立刻挂上「授权已失效」，还会弹一条
 * 让用户去重新生成授权码的提醒。可 QQ 在连接数超限、邮箱被别的客户端占着、系统忙时
 * 同样回 `NO`，这些下一轮重试就好——误报一次就要用户白折腾一遍授权码。
 */
class MailAuthFailureClassifyTest {

    @Test
    fun `QQ 授权码错误算授权失败`() {
        assertTrue(
            isAuthFailureReply(
                "A1 NO [AUTHENTICATIONFAILED] Login fail. Please enter your authorization code to login.",
            ),
        )
    }

    @Test
    fun `中文授权码提示也算授权失败`() {
        assertTrue(isAuthFailureReply("A1 NO 登录失败，请使用授权码登录"))
    }

    @Test
    fun `连接数超限只是临时失败`() {
        assertFalse(isAuthFailureReply("A1 NO [LIMIT] Too many simultaneous connections"))
    }

    @Test
    fun `邮箱被别的客户端占着只是临时失败`() {
        assertFalse(isAuthFailureReply("A1 NO [INUSE] Mailbox is in use by another session"))
    }

    @Test
    fun `空回复不算授权失败`() {
        assertFalse(isAuthFailureReply(""))
        assertFalse(isAuthFailureReply("   "))
    }
}
