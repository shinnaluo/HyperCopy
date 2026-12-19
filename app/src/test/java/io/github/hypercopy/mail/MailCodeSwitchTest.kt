package io.github.hypercopy.mail

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 邮箱验证码总开关有两个入口（设置页那张卡、详情页顶部），但只能有一套副作用。
 *
 * 以前只有设置页能开关，从首页「授权码失效」那条提醒直接点进详情页时找不到开关，
 * 页面上只写着「先在上面打开」——那里并没有「上面」。补了详情页的开关之后，
 * 两处的「写盘 + 排/撤闹钟」必须走同一个函数，否则以后改一处就会漂。
 */
class MailCodeSwitchTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private val helper by lazy { read("src/main/java/io/github/hypercopy/mail/MailCodeSwitch.kt") }
    private val settingsTab by lazy { read("src/main/java/io/github/hypercopy/ui/framework/AppSettingsTab.kt") }
    private val activity by lazy { read("src/main/java/io/github/hypercopy/ui/activities/MailCodeActivity.kt") }
    private val page by lazy { read("src/main/java/io/github/hypercopy/ui/pages/mailcode/MailCodePage.kt") }
    private val cards by lazy { read("src/main/java/io/github/hypercopy/ui/pages/mailcode/MailCodeCards.kt") }

    @Test
    fun `开关写盘与闹钟只在同一个函数里`() {
        if (helper.isEmpty()) return
        assertTrue(
            "两处入口都要靠它，写盘和排/撤闹钟都在里面",
            helper.contains("fun setMailCodeEnabled(context: Context, enabled: Boolean)"),
        )
        assertTrue(helper.contains("persistMailCodeEnabled(enabled)"))
        assertTrue(helper.contains("MailCodePoller.resetBackoff(app)"))
        assertTrue(helper.contains("MailCodePoller.cancel(app)"))
    }

    @Test
    fun `两处入口都走同一个函数`() {
        if (settingsTab.isEmpty() || activity.isEmpty()) return
        assertTrue("设置页那张卡的开关", settingsTab.contains("setMailCodeEnabled(context, enabled)"))
        assertTrue("详情页顶部的开关", activity.contains("setMailCodeEnabled(this@MailCodeActivity, enabled)"))
        // 副作用不许在入口里再写一遍：出现了就说明这套逻辑又分叉了
        assertEquals("设置页不再直接撤闹钟", 0, occurrences(settingsTab, "MailCodePoller.cancel("))
        assertEquals("详情页不直接碰闹钟", 0, occurrences(activity, "MailCodePoller."))
    }

    @Test
    fun `详情页把总开关摆在最前面`() {
        if (page.isEmpty() || cards.isEmpty()) return
        assertTrue("页面顶部要有这张卡", page.contains("MailSwitchCard("))
        assertTrue("开关状态来自整页读到的 enabled", page.contains("enabled = info.enabled"))
        assertTrue("改动要回给调用方统一处理", page.contains("onMailCodeEnabledChange(next)"))
        assertTrue("卡片本身", cards.contains("fun MailSwitchCard("))
        // 「先在上面打开」这条提示成立的前提就是页面上真有这个开关
        assertTrue("页面上方确实有开关", page.indexOf("MailSwitchCard(") < page.indexOf("mail_code_qq_title"))
    }

    private fun occurrences(haystack: String, needle: String): Int {
        var count = 0
        var index = haystack.indexOf(needle)
        while (index >= 0) {
            count++
            index = haystack.indexOf(needle, index + needle.length)
        }
        return count
    }
}
