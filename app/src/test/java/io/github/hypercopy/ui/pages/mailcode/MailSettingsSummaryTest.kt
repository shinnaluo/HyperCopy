package io.github.hypercopy.ui.pages.mailcode

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 设置列表那行摘要讲的必须和详情页一致。
 *
 * v1.276 把详情页的「其他邮箱待开发」改成了「走同一条通知监听，不用另外填账号」——
 * 网易、Gmail、Outlook 的通知本来就能被同一条监听接到。设置列表那行摘要却还留着
 * 「QQ 邮箱已接入，其余邮箱待开发」，同一件事在两页说成两种状态；而且「QQ 邮箱已接入」
 * 这半句在用户还没填账号、或 QQ 邮箱通知被关掉时也是假的（列表这行看不到 AppOps，
 * 判断不了）。摘要只说开关本身在做什么，具体哪个邮箱接通了交给详情页。
 */
class MailSettingsSummaryTest {

    private fun strings(locale: String): String {
        val file = File("src/main/res/values$locale/strings.xml")
        return if (file.exists()) file.readText() else ""
    }

    private fun value(xml: String, key: String): String {
        val m = Regex("<string name=\"$key\">(.*?)</string>").find(xml)
        return m?.groupValues?.get(1) ?: ""
    }

    @Test
    fun `开启时的摘要不再给别的邮箱下待开发的结论`() {
        val zh = value(strings(""), "settings_mail_code_granted")
        val en = value(strings("-en"), "settings_mail_code_granted")
        if (zh.isEmpty() && en.isEmpty()) return
        assertFalse("详情页已经说其他邮箱同走一条监听，这里不能再写着待开发", zh.contains("待开发"))
        assertFalse("英文同理", en.contains("in progress"))
        assertTrue("开关开着要有对应的说法", zh.isNotBlank() && en.isNotBlank())
    }

    @Test
    fun `摘要不再替用户断言 QQ 邮箱已经接上`() {
        val zh = value(strings(""), "settings_mail_code_granted")
        val en = value(strings("-en"), "settings_mail_code_granted")
        // 这一行读不到 AppOps / 通知使用权，说「已接入」在没配好时就是一句假话
        assertFalse(zh, zh.contains("已接入"))
        assertFalse(en, en.contains("is supported"))
        assertFalse(en, en.contains("supported"))
    }

    @Test
    fun `开与关两条摘要是同一个句式`() {
        val zhOn = value(strings(""), "settings_mail_code_granted")
        val zhOff = value(strings(""), "settings_mail_code_summary")
        val enOn = value(strings("-en"), "settings_mail_code_granted")
        val enOff = value(strings("-en"), "settings_mail_code_summary")
        if (zhOff.isEmpty() || enOff.isEmpty()) return
        // 两条都讲「从哪取码」，不再一条讲开关、一条讲接入情况
        listOf(zhOn, zhOff).forEach { assertTrue(it, it.contains("验证码")) }
        listOf(enOn, enOff).forEach { assertTrue(it, it.contains("inbox")) }
    }
}
