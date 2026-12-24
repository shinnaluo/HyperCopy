package io.github.hypercopy.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 验证码到期清理的判定：只有「剪贴板里还是这条码」才清，别的一概不动。
 *
 * 延时调度和剪贴板读写跑不了 JVM 单测，但最容易出错的恰恰是这条判定——
 * 判宽了会把用户后来复制的内容删掉。
 */
class SmsCodeClipboardExpiryTest {

    @Test
    fun clearsWhenClipboardStillHoldsCode() {
        assertTrue(SmsCodeClipboardExpiry.shouldClear("123456", "123456"))
    }

    @Test
    fun keepsContentTheUserCopiedAfterwards() {
        assertFalse(SmsCodeClipboardExpiry.shouldClear("https://example.com/a", "123456"))
    }

    @Test
    fun keepsEmptyClipboard() {
        // 用户手动清空过，没必要再清一次
        assertFalse(SmsCodeClipboardExpiry.shouldClear(null, "123456"))
        assertFalse(SmsCodeClipboardExpiry.shouldClear("", "123456"))
    }

    @Test
    fun neverClearsWithoutExpectedCode() {
        assertFalse(SmsCodeClipboardExpiry.shouldClear("", ""))
        assertFalse(SmsCodeClipboardExpiry.shouldClear("123456", ""))
    }

    @Test
    fun ttlLeavesRoomForPastingButStaysUnderCodeLifetime() {
        // 2 分钟：够用户切到输入框粘贴，又短于绝大多数验证码有效期
        assertEquals(120_000L, SmsCodeClipboardExpiry.TTL_MILLIS)
    }
}
