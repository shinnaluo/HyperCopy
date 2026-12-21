package io.github.hypercopy.ui.components

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「这一行正忙着」只有一种画法。
 *
 * 云规则页的下载行早就是「尾部 20dp 小转圈 + 不可点」，邮箱验证码页的「立即检查」却只把
 * 副标题改成「正在检查…」，箭头还亮着、行还能点——同一个状态两种样子，用户按下去没反应
 * 会以为按钮坏了。这里钉住：转圈只从 [SettingsRowProgress] 出，两种状态都按约定切。
 */
class SettingsRowProgressSourceTest {

    private fun source(path: String): String =
        File(path).readText()
            .replace(Regex("""/\*.*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")

    private val components by lazy {
        source("src/main/java/io/github/hypercopy/ui/components/SettingsComponents.kt")
    }

    private val mailCards by lazy {
        source("src/main/java/io/github/hypercopy/ui/pages/mailcode/MailCodeCards.kt")
    }

    private val cloudRules by lazy {
        source("src/main/java/io/github/hypercopy/ui/pages/rules/CloudRulesPage.kt")
    }

    @Test
    fun 转圈只从一处出() {
        assertTrue(
            "统一画法要在 SettingsComponents 里",
            components.contains("fun SettingsRowProgress()"),
        )
        assertTrue(
            "尺寸必须是 20dp / 2dp 线宽，和云规则页原来那枚一致",
            components.contains("CircularProgressIndicator(size = 20.dp, strokeWidth = 2.dp)"),
        )
        assertFalse(
            "页面里不许再自己拼转圈，否则尺寸迟早漂开",
            cloudRules.contains("CircularProgressIndicator"),
        )
        assertEquals(
            "云规则页两处下载行都要换成统一画法",
            2,
            Regex("""SettingsRowProgress\(\)""").findAll(cloudRules).count(),
        )
    }

    @Test
    fun 立即检查跑起来时转圈且不可点() {
        val row = mailCards.substringAfter("internal fun MailProgressCard(")
        assertTrue("跑起来要转圈", row.contains("SettingsRowProgress()"))
        assertTrue(
            "转圈时这一行不能再点，否则点了没反应",
            row.contains("onClick = if (checking) null else onCheckNow"),
        )
        assertTrue(
            "没跑的时候仍是带箭头的普通可点行",
            row.contains("SettingsArrow()"),
        )
    }
}
