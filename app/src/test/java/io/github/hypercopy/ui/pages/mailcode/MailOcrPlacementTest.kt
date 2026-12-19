package io.github.hypercopy.ui.pages.mailcode

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「识别图片验证码」这个开关管着谁。
 *
 * 它以前排在 QQ 邮箱那张卡的最后一行，注释还写着「图片码只走 IMAP 这条路：通知里没有图片可认」。
 * 可通知监听那条路本来就认通知里的图（`MailCodeNotificationListener.tryImageThenPoll`），
 * 只靠通知、不配 IMAP 的网易 / Gmail / Outlook 用户同样归它管——开关藏在 QQ 分组里，
 * 这批用户要么找不到，要么以为与自己无关，通知里那张带码的图就永远认不出来。
 *
 * 所以它现在是一张独立的卡，位置在 QQ 分组之外；这几条把位置钉住，防止以后又被塞回某张卡里。
 */
class MailOcrPlacementTest {

    private fun read(path: String): List<String>? {
        val file = File(path)
        if (!file.exists()) return null
        return file.readLines().filterNot { it.trimStart().startsWith("//") }
    }

    private val cardsPath = "src/main/java/io/github/hypercopy/ui/pages/mailcode/MailCodeCards.kt"
    private val pagePath = "src/main/java/io/github/hypercopy/ui/pages/mailcode/MailCodePage.kt"

    @Test
    fun `图片码开关不在 QQ 邮箱那张卡里`() {
        val lines = read(cardsPath) ?: return
        val start = lines.indexOfFirst { it.contains("internal fun MailQqCard(") }
        assertTrue("找不到 MailQqCard", start >= 0)
        val end = lines.indexOfFirst { it.contains("internal fun MailProgressCard(") }
        assertTrue("找不到 MailProgressCard", end > start)
        val body = lines.subList(start, end).joinToString("\n")
        assertTrue(
            "QQ 卡片里不该再出现图片码那一行：它对所有邮箱都生效",
            !body.contains("R.string.mail_code_ocr_title"),
        )
        assertTrue(
            "QQ 卡片也不该再收 ocrEnabled / onToggleOcr 这两个形参",
            !body.contains("ocrEnabled") && !body.contains("onToggleOcr"),
        )
    }

    @Test
    fun `图片码有自己的卡片，并且用开关行`() {
        val lines = read(cardsPath) ?: return
        val start = lines.indexOfFirst { it.contains("internal fun MailOcrCard(") }
        assertTrue("找不到 MailOcrCard", start >= 0)
        val rest = lines.drop(start + 1)
        val end = rest.indexOfFirst { it.contains("internal fun ") || it.contains("private fun ") }
        val body = (if (end < 0) rest else rest.take(end)).joinToString("\n")
        assertTrue("卡片要用带图标的开关行，标题才和下面几张卡对齐", body.contains("SwitchAction("))
        assertTrue("标题走资源", body.contains("R.string.mail_code_ocr_title"))
        assertTrue("说明走资源", body.contains("R.string.mail_code_ocr_summary"))
    }

    @Test
    fun `页面上这张卡排在 QQ 分组之前，且仍然落盘`() {
        val lines = read(pagePath) ?: return
        val text = lines.joinToString("\n")
        val hits = Regex("MailOcrCard\\(").findAll(text).count()
        assertTrue("页面上 MailOcrCard 应该只有一处，实际 $hits", hits == 1)
        val ocr = text.indexOf("MailOcrCard(")
        val qqGroup = text.indexOf("R.string.mail_code_qq_title")
        assertTrue("找不到 QQ 分组标题", qqGroup >= 0)
        assertTrue("图片码卡片应该排在 QQ 分组之前", ocr in 0 until qqGroup)
        assertTrue("开关改完要落盘", text.contains("persistMailOcrEnabled("))
    }
}
