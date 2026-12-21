package io.github.hypercopy.mail

import java.io.File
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
        assertTrue(
            "开跑前要清掉待查，否则每次亮屏都强查一轮",
            poller.contains("if (pending) settings.persistMailUrgentPending(false)"),
        )
        // 清的位置在真正下发之前，冷却挡回时不清（还没兑现）
        val body = poller.substringAfter("fun requestPoll(").substringBefore("pollExecutor().execute")
        assertTrue(
            "清标记必须排在冷却判定之后",
            body.indexOf("persistMailUrgentPending(false)") > body.indexOf("sinceLast in 0 until cooldown"),
        )
    }

    @Test
    fun 待查标记有持久化() {
        assertTrue(store.contains("fun readMailUrgentPending()"))
        assertTrue(store.contains("fun persistMailUrgentPending("))
        assertTrue("键要落在 Config 里", store.contains("Config.KEY_MAIL_URGENT_PENDING"))
    }
}
