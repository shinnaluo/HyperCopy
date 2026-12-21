package io.github.hypercopy.mail

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 息屏时的邮件通知不能白丢。
 *
 * 最常见的真实场景是：在电脑上点了「发验证码」，手机在桌上息屏。QQ 邮箱弹通知那一下手机还没亮，
 * 轮询按设计不跑（要连 TLS，锁屏里跑纯费电），可这一笔信号是整条链路里最值钱的——
 * 如果就这么 return 掉，用户解锁后只能等 2–15 分钟的「顺手查一下」，码早过期。
 * 所以息屏时记一笔待查，亮屏第一下按强查补上。这里钉住这个接线。
 */
class MailUrgentDeferralTest {

    private val poller: String by lazy {
        File("src/main/java/io/github/hypercopy/mail/MailCodePoller.kt")
            .readText()
            .replace(Regex("""/\*.*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")
    }

    private val store: String by lazy {
        File("src/main/java/io/github/hypercopy/data/settings/MailAccountStore.kt")
            .readText()
            .replace(Regex("""/\*.*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")
    }

    @Test
    fun 息屏时强信号记为待查而不是丢掉() {
        val gate = poller.substringAfter("if (!isInteractive(app)) {").substringBefore("\n        }")
        assertTrue("息屏分支要落待查标记", gate.contains("persistMailUrgentPending(true)"))
        assertTrue("只有强信号才值得留待查", gate.contains("urgent"))
    }

    @Test
    fun 亮屏首下行当强查() {
        assertTrue(
            "待查要在冷却判定之前并进强信号",
            poller.contains("val strong = urgent || pending"),
        )
        // 强查走 30 秒防抖，而不是 2–15 分钟的顺手查冷却
        val cooldown = poller.substringAfter("val cooldown = if (strong) {").substringBefore("}")
        assertTrue(cooldown.contains("URGENT_DEBOUNCE_MILLIS"))
    }

    @Test
    fun 待查只用一次() {
        // 兑现点从 requestPoll 挪到 pollNow：闹钟和界面「立即检查」也走 pollNow，
        // 只在 requestPoll 里清的话，这两条路兑过之后标记还挂着，下一次亮屏白打一轮连查
        val body = poller
            .substringAfter("fun pollNow(")
            .substringBefore("val previous = settings.readMailStatus()")
        assertTrue(
            "真开跑前要清掉待查，否则每次亮屏都强查一轮",
            body.contains("settings.persistMailUrgentPending(false)"),
        )
        assertTrue(
            "清标记必须排在开关与账号两道闸之后：被闸挡回的那一轮并没有真的查",
            body.indexOf("persistMailUrgentPending(false)") > body.indexOf("hasMailImapAccount()"),
        )
        assertFalse(
            "requestPoll 不再自己清，同一个状态只留一个兑现点",
            poller.substringAfter("fun requestPoll(").substringBefore("fun burst(")
                .contains("persistMailUrgentPending(false)"),
        )
    }

    @Test
    fun 关掉总开关时待查作废() {
        val switch = File("src/main/java/io/github/hypercopy/mail/MailCodeSwitch.kt")
            .readText()
            .replace(Regex("""/\*.*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")
        assertTrue(
            "关掉开关要把待查清掉，不然重新打开后第一下亮屏会白跑一轮 55 秒连查",
            switch.contains("persistMailUrgentPending(false)"),
        )
    }

    @Test
    fun 待查标记有持久化() {
        assertTrue(store.contains("fun readMailUrgentPending()"))
        assertTrue(store.contains("fun persistMailUrgentPending("))
        assertTrue("键要落在 Config 里", store.contains("Config.KEY_MAIL_URGENT_PENDING"))
    }
}
