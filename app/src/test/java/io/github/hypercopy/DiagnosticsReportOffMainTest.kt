package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 诊断页的「分享报告 / 复制报告」不该在主线程上读盘。
 *
 * `ResultCard` 里那份报告不是纯字符串拼接：它要读拦截配置（`SmsBlockRepository.read()`，
 * 走 `AtomicWrite.read` 把 `hypercopy_sms_block.json` 整份读文本 + `JSONObject` 解析）、
 * 事件记录（`EventLogRepository.read()`，`JsonListStore.readItems` 读 `hypercopy_events.json`
 * 整份解析成最多 100+30+200 条对象）以及十几次 prefs。这些原本都写在 `onClick` 里同步执行，
 * 点一下按钮主线程就要停几百毫秒，机器慢、记录多的时候接近 ANR 的观感。
 *
 * 现在整段包进 `withContext(Dispatchers.IO)`，两个按钮都在 `scope.launch` 里 await 结果。
 * 但剪贴板写入 + 回读校验必须留在主线程：Android 10 起后台读剪贴板一律 null，挪到 IO 上
 * 校验必然失败，会把「复制成功」误报成失败。
 */
class DiagnosticsReportOffMainTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private val cards = read("src/main/java/io/github/hypercopy/ui/pages/diagnostics/DiagnosticsDetailCards.kt")

    private fun reportBlock(): String {
        if (cards.isEmpty()) return ""
        return cards.substringAfter("val reportText: suspend () -> String = {", "")
            .substringBefore("TextButton(")
    }

    @Test
    fun `报告在 IO 线程上算`() {
        val block = reportBlock()
        assertTrue("没找到报告生成块", block.isNotEmpty())
        assertTrue("reportText 必须是 suspend 且在 IO 上算", block.contains("withContext(Dispatchers.IO)"))
    }

    @Test
    fun `这份报告确实会读盘`() {
        val block = reportBlock()
        if (block.isEmpty()) return
        assertTrue("报告会读拦截配置", block.contains("SmsBlockRepository(context).read()"))
        assertTrue("报告会读事件记录", block.contains("EventLogRepository.read(context)"))
        assertTrue("报告会读 prefs", block.contains("settings.readLinkInterceptEnabled()"))
    }

    @Test
    fun `两个按钮都在协程里等结果`() {
        if (cards.isEmpty()) return
        val after = cards.substringAfter("Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End)")
        val launches = Regex("scope\\.launch").findAll(after).count()
        assertTrue("两个按钮各起一次协程，实际 $launches", launches >= 2)
        assertTrue("两个按钮都调用了报告", after.split("reportText()").size - 1 >= 2)
    }

    @Test
    fun `写剪贴板那一步不离开主线程`() {
        if (cards.isEmpty()) return
        // copyVerified 要读回剪贴板做校验：在后台线程读必然拿到 null，
        // 所以它只能待在协程回到主线程之后，不能塞进 withContext(IO)
        val ioBlocks = Regex("withContext\\(Dispatchers\\.IO\\)\\s*\\{[^}]*copyVerified", RegexOption.DOT_MATCHES_ALL)
        assertFalse("copyVerified 不能放在 IO 块里", ioBlocks.containsMatchIn(cards))
    }
}
