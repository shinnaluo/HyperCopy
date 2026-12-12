package io.github.hypercopy.mail

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 旧邮件判定。
 *
 * 兜底通道翻的是「最近 7 天」那一批，里面很容易躺着几天前的验证码。旧码写进剪贴板比什么都不做
 * 更糟——用户会拿着过期码反复填错，还以为是模块坏了。
 */
class MailRecencyTest {

    private val now = 1_700_000_000_000L

    @Test
    fun acceptsMailWithinWindow() {
        assertTrue(MailRecency.isFresh(now - 2 * 60_000L, now, 30L))
    }

    @Test
    fun rejectsMailOlderThanWindow() {
        // 三天前那封验证码邮件：不该再被提取
        assertFalse(MailRecency.isFresh(now - 3 * 24 * 60 * 60_000L, now, 30L))
        assertFalse(MailRecency.isFresh(now - 31 * 60_000L, now, 30L))
    }

    @Test
    fun trustsMailWithoutParsableDate() {
        // 没有 Date: 头的邮件不当旧邮件处理，否则正常验证码会被误拦
        assertTrue(MailRecency.isFresh(0L, now, 30L))
    }

    @Test
    fun acceptsMailFromTheFuture() {
        // 服务器时间比本机快时会出现「未来邮件」，不能因此丢掉刚到的验证码
        assertTrue(MailRecency.isFresh(now + 5 * 60_000L, now, 30L))
    }
}