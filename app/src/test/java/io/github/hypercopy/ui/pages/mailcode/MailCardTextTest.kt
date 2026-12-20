package io.github.hypercopy.ui.pages.mailcode

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 邮箱页各张卡的文案口径。
 *
 * 三处都在讲同一件事，却各说各的：页脚那段说明被借去当「立即检查」的副标题（同一屏说两遍）；
 * 进度卡第二行把上面那行的结论原样抄成标题；「其他邮箱」三行写「待开发」，而内置名单里
 * 网易 / Gmail / Outlook 本来就在，通知监听一开就能取到码。
 */
class MailCardTextTest {

    private fun cards(): List<String> {
        val file = File("src/main/java/io/github/hypercopy/ui/pages/mailcode/MailCodeCards.kt")
        if (!file.exists()) return emptyList()
        return file.readLines().filterNot { it.trimStart().startsWith("//") }
    }

    private fun strings(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    /** 取某个 composable 的函数体行（从签名到下一个 `internal fun` / `private fun`）。 */
    private fun body(lines: List<String>, signature: String): String {
        val start = lines.indexOfFirst { it.contains(signature) }
        assertTrue("找不到 $signature", start >= 0)
        val rest = lines.drop(start + 1)
        val end = rest.indexOfFirst { it.contains("internal fun ") || it.contains("private fun ") }
        return (if (end < 0) rest else rest.take(end)).joinToString("\n")
    }

    @Test
    fun `页脚那段说明只在页脚出现一次`() {
        val lines = cards()
        if (lines.isEmpty()) return
        val hits = lines.count { it.contains("R.string.mail_code_footnote") }
        assertTrue("页脚说明被复用了 $hits 处，应该只有 MailFootnote 那一处", hits == 1)
        val progress = body(lines, "internal fun MailProgressCard(")
        assertTrue("立即检查那一行的副标题不该借页脚", !progress.contains("R.string.mail_code_footnote"))
        assertTrue("立即检查那一行要有自己的副标题", progress.contains("R.string.mail_code_check_summary"))
    }

    @Test
    fun `进度卡第二行不把上面那行的结论再抄一遍`() {
        val lines = cards()
        if (lines.isEmpty()) return
        val progress = body(lines, "internal fun MailProgressCard(")
        val start = progress.indexOf("if (statusAt > 0L && !statusReady)")
        assertTrue("找不到结论时间那一行", start >= 0)
        // 这一行的参数里本来就有 `{ ... }`（图标槽占位是个 lambda），不能拿第一个 `}` 当结尾，
        // 往后取几行就够看清它的标题和副标题
        val block = progress.substring(start).lines().take(8).joinToString("\n")
        assertTrue("第二行要有自己的标题文案", block.contains("R.string.mail_code_progress_status_at"))
        assertTrue("第二行不该再重复 statusText", !block.contains("statusText"))
    }

    @Test
    fun `其他邮箱不再说待开发`() {
        val lines = cards()
        if (lines.isEmpty()) return
        val others = body(lines, "internal fun MailOthersCard(")
        assertTrue("其他邮箱要有真话可说的副标题", others.contains("R.string.mail_code_others_summary"))
        assertTrue("其他邮箱不该再说待开发", !others.contains("mail_code_status_pending"))
        assertTrue(
            "待开发的串已经没人用，不该留在 strings 里",
            !strings("src/main/res/values/strings.xml").contains("mail_code_status_pending") &&
                !strings("src/main/res/values-en/strings.xml").contains("mail_code_status_pending"),
        )
    }
}
