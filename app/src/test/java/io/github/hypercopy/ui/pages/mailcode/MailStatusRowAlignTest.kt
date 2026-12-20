package io.github.hypercopy.ui.pages.mailcode

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 取码进度卡里那条「结论时间」是上一行的续行，但也不能因此缩进去。
 *
 * 一张卡里上面几行都带图标，标题从图标槽后面（卡片左边 54dp）起；这一行只是接着上一行说明
 * 「结论是几点下的」，给它配个假图标会和上一行抢意思，可不给图标它就从 14dp 起，比同一张卡里
 * 其它行整块左移 40dp，看上去像另一张卡的行。所以用一个只占槽、不画图标的行首把它按住。
 *
 * 顺便钉住这卡里每一行都得有图标或图标槽占位，免得下次再加行时又漏一个。
 */
class MailStatusRowAlignTest {

    private val cardsPath = "src/main/java/io/github/hypercopy/ui/pages/mailcode/MailCodeCards.kt"
    private val componentsPath = "src/main/java/io/github/hypercopy/ui/components/SettingsComponents.kt"

    private fun lines(path: String): List<String>? {
        val file = File(path)
        if (!file.exists()) return null
        return file.readLines().filterNot { it.trimStart().startsWith("//") }
    }

    /** 取一个函数的函数体行：从签名到下一个函数声明（含 `fun` 不带可见性修饰的）。 */
    private fun block(lines: List<String>, signature: String): String {
        val start = lines.indexOfFirst { it.contains(signature) }
        if (start < 0) return ""
        val rest = lines.drop(start + 1)
        val end = rest.indexOfFirst { Regex("""^\s*(?:internal |private )?fun """).containsMatchIn(it) }
        return (if (end < 0) rest else rest.take(end)).joinToString("\n")
    }

    @Test
    fun `图标槽占位只占宽度不画图标`() {
        val lines = lines(componentsPath) ?: return
        val body = block(lines, "fun SettingsIconGap(")
        assertTrue("找不到 SettingsIconGap", body.isNotEmpty())
        assertTrue("占位要用 SettingsIconSlotWidth，否则和真图标槽对不上", body.contains("SettingsIconSlotWidth"))
        assertTrue("占位不该画图标", !body.contains("Icon("))
    }

    @Test
    fun `结论时间那行用图标槽占位`() {
        val lines = lines(cardsPath) ?: return
        val card = block(lines, "internal fun MailProgressCard(")
        assertTrue("找不到 MailProgressCard", card.isNotEmpty())
        val body = card.lines()
        val rowIndex = body.indexOfFirst { it.contains("R.string.mail_code_progress_status_at") }
        assertTrue("找不到「结论时间」这一行", rowIndex >= 0)
        val context = body.subList(maxOf(0, rowIndex - 3), minOf(body.size, rowIndex + 1)).joinToString("\n")
        assertTrue("「结论时间」这行得用 SettingsIconGap 占位，否则比同卡其它行左移 40dp", context.contains("leading = { SettingsIconGap() }"))
    }

    @Test
    fun `进度卡每一行都有图标或图标槽占位`() {
        val lines = lines(cardsPath) ?: return
        val card = block(lines, "internal fun MailProgressCard(")
        assertTrue("找不到 MailProgressCard", card.isNotEmpty())
        val body = card.lines()
        val rows = body.withIndex().filter { it.value.trim() == "SettingsRow(" }
        assertTrue("进度卡里一条行都没找到", rows.isNotEmpty())
        for ((index, _) in rows) {
            val args = body.drop(index).take(5).joinToString("\n")
            assertTrue(
                "第 ${index + 1} 行这条 SettingsRow 既没图标也没图标槽占位，标题会和同卡其它行错开",
                args.contains("icon = ") || args.contains("leading = "),
            )
        }
    }
}
