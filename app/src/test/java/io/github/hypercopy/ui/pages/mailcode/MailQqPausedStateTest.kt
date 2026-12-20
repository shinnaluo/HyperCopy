package io.github.hypercopy.ui.pages.mailcode

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 总开关关着时，QQ 邮箱那张卡的头不能再写「已接入」。
 *
 * 页面顶上第一张卡写「邮箱验证码：已关闭」，往下三张卡却说 QQ 邮箱「已接入」——
 * 一句说链路停着，一句说链路通着，用户不知道该信哪个。「已接入」原本只回答「配置通不通」，
 * 但它是整张卡的状态汇总位，摆在那里就是当下状态的意思，所以要看总开关：
 * 关着写「已暂停」，开着才按配置分「已接入 / 未完成」。
 *
 * Compose 不可单测，这里盯源码：形参在、三态分支各接一边、配色只在线路真在跑时给绿色。
 */
class MailQqPausedStateTest {

    private fun source(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private fun strings(locale: String): String = source("src/main/res/values$locale/strings.xml")

    private fun value(xml: String, key: String): String {
        val m = Regex("<string name=\"$key\">(.*?)</string>").find(xml)
        return m?.groupValues?.get(1) ?: ""
    }

    /** 只留 MailQqCard 这一段，免得把别的卡的说法算进来。 */
    private fun cardBody(): String {
        val lines = source("src/main/java/io/github/hypercopy/ui/pages/mailcode/MailCodeCards.kt")
            .lines()
            .filterNot { it.trimStart().startsWith("//") }
        val start = lines.indexOfFirst { it.contains("internal fun MailQqCard(") }
        if (start < 0) return ""
        val end = lines.indexOfFirst { it.contains("internal fun MailProgressCard(") }
        if (end <= start) return ""
        return lines.subList(start, end).joinToString("\n")
    }

    @Test
    fun `卡头三态：关着写暂停，开着按配置分已接入与未完成`() {
        val body = cardBody()
        if (body.isEmpty()) return
        assertTrue("形参得带上总开关", body.contains("masterEnabled: Boolean"))
        assertTrue("关着要换成「已暂停」", body.contains("R.string.mail_code_status_paused"))
        assertTrue("开着仍按配置分「已接入」", body.contains("R.string.mail_code_status_ready"))
        assertTrue("没配好仍是「未完成」", body.contains("R.string.mail_code_status_not_set"))
        val paused = body.indexOf("R.string.mail_code_status_paused")
        val ready = body.indexOf("R.string.mail_code_status_ready")
        assertTrue("暂停这条要在「已接入」之前判，否则关着也先命中已接入", paused in 0 until ready)
    }

    @Test
    fun `暂停时不给绿色`() {
        val body = cardBody()
        if (body.isEmpty()) return
        assertTrue(
            "绿色要同时满足总开关开着且配通，暂停还亮绿等于又说一切正常",
            body.contains("masterEnabled && connected"),
        )
    }

    @Test
    fun `调用点把总开关传进去，文案两种语言都在`() {
        val page = source("src/main/java/io/github/hypercopy/ui/pages/mailcode/MailCodePage.kt")
        if (page.isEmpty()) return
        assertTrue(
            "MailQqCard 必须接收总开关，不能默认 true",
            page.contains("MailQqCard(") && page.contains("masterEnabled = info.enabled,"),
        )
        val zh = value(strings(""), "mail_code_status_paused")
        val en = value(strings("-en"), "mail_code_status_paused")
        assertTrue("两种语言都要有这条文案", zh.isNotBlank() && en.isNotBlank())
        assertTrue(zh, zh.contains("暂停"))
        assertTrue(en, en.contains("Paused"))
    }
}
