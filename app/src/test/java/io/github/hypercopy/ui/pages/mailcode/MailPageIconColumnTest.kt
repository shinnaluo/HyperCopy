package io.github.hypercopy.ui.pages.mailcode

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 邮箱详情这一页的行文字得落在同一条竖线上。
 *
 * `SettingsRow` 带图标时会先占一个 32dp 的图标槽、再留 8dp，所以标题从卡片左边 54dp 起；
 * 不带图标就只有 14dp 的卡片内边距。页面上大部分卡（QQ、取码进度、自定义客户端）都是带图标的行，
 * 于是顶部两张单开关卡如果走不带图标的 `SwitchRow`，标题会比下面矮进去 40dp——一屏之内两个
 * 文字列，看着像排版塌了。
 *
 * `SwitchRow` 留给自己是「卡片内部的二级开关」那种场合，这一页没有这种处境，所以整页不许再用它。
 */
class MailPageIconColumnTest {

    private val cardsPath = "src/main/java/io/github/hypercopy/ui/pages/mailcode/MailCodeCards.kt"

    private fun lines(): List<String>? {
        val file = File(cardsPath)
        if (!file.exists()) return null
        return file.readLines().filterNot { it.trimStart().startsWith("//") }
    }

    private fun body(lines: List<String>, signature: String): String {
        val start = lines.indexOfFirst { it.contains(signature) }
        if (start < 0) return ""
        val rest = lines.drop(start + 1)
        val end = rest.indexOfFirst { it.contains("internal fun ") || it.contains("private fun ") }
        return (if (end < 0) rest else rest.take(end)).joinToString("\n")
    }

    @Test
    fun `这一页不再用不带图标的开关行`() {
        val lines = lines() ?: return
        val text = lines.joinToString("\n")
        assertFalse(
            "不带图标的开关行会让标题缩进 40dp，和整页其它行不齐",
            text.contains("SwitchRow("),
        )
    }

    @Test
    fun `顶部两张单开关卡都带图标`() {
        val lines = lines() ?: return
        for (signature in listOf("internal fun MailSwitchCard(", "internal fun MailOcrCard(")) {
            val block = body(lines, signature)
            assertTrue("找不到 $signature", block.isNotEmpty())
            assertTrue("$signature 要用带图标的开关行", block.contains("SwitchAction("))
            assertTrue("$signature 得给图标，否则又缩进到 14dp", block.contains("icon = "))
        }
    }
}
