package io.github.hypercopy.mail

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 强信号之后的连查。
 *
 * 通知在邮件客户端取到信的那一刻就弹了，而邮件真正落进 IMAP 可能还差一两秒。
 * 只查一次就收手，第一次很容易空手，然后就是干等一小时闹钟——用户那头还是「没反应」，
 * 这就是这条连查要解决的问题。这里只钉住边界：够快、够短、抓不到就收。
 */
class MailCodePollerBurstTest {

    private val source: String by lazy {
        File("src/main/java/io/github/hypercopy/mail/MailCodePoller.kt")
            .readText()
            .replace(Regex("""/\*.*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")
    }

    @Test
    fun 第一次补查要快() {
        assertTrue("第一跳超过 5 秒就不叫强信号了", MailCodePoller.BURST_DELAYS_MILLIS.first() <= 5_000L)
    }

    @Test
    fun 连查不会无限跑() {
        val total = MailCodePoller.BURST_DELAYS_MILLIS.sum()
        assertTrue("一次强信号最多盯 ${total / 1000}s，太久了", total <= 90_000L)
        assertTrue("至少要补两次，否则等于只查一次", MailCodePoller.BURST_DELAYS_MILLIS.size >= 2)
        // 间隔递增：邮件刚到的概率最大，越往后越该放手
        val delays = MailCodePoller.BURST_DELAYS_MILLIS.toList()
        assertEquals(delays.sorted(), delays)
    }

    @Test
    fun 只有强信号才连查() {
        assertTrue(
            "只有强信号（urgent 或息屏攒下的待查）才连查，普通亮屏补查不该盯电池",
            source.contains("if (strong) runCatching { burst(app) }"),
        )
    }

    @Test
    fun 抓到邮件就收手() {
        // 判停靠空查连击：pollNow 抓到邮件会把它清零
        val keep = source.substringAfter("private fun shouldKeepBursting(")
            .substringBefore("fun pollNow(")
        assertTrue(keep.contains("readMailEmptyStreak() > 0"))
        // 关掉开关 / 清掉账号 / 息屏都要立刻停
        assertTrue(keep.contains("readMailCodeEnabled()"))
        assertTrue(keep.contains("hasMailImapAccount()"))
        assertTrue(keep.contains("isInteractive("))
    }
}
