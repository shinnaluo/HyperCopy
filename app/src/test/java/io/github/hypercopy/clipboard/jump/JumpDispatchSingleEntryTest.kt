package io.github.hypercopy.clipboard.jump

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 三种跳转只许有一个分发点。
 *
 * 「没有通知、直接跳」和「点了通知」以前各写一份 `when (jump)`，两份各自演化后已经出现过
 * 差异：直接跳那条会先查目标 App 在不在该用户下，点通知那条不查，同一个系统链接换个入口
 * 行为就不一样。现在统一在 `dispatchJump` 里，两条入口只传 userId 和预加载的 WebView。
 */
class JumpDispatchSingleEntryTest {

    private val path = "src/main/java/io/github/hypercopy/clipboard/jump/PendingJumpCoordinator.kt"

    private fun source(): String? = File(path).takeIf { it.exists() }?.readText()

    private fun count(text: String, needle: String): Int =
        Regex(Regex.escape(needle)).findAll(text).count()

    @Test
    fun `跳转分发只有一处 when 和一个函数`() {
        val text = source() ?: return
        // 全仓只该有两处 when (jump)：dispatchJump 分发、recordJump 取链接
        assertEquals("when (jump) 只应有分发与记录两处", 2, count(text, "when (jump) {"))
        val confirmBody = text.substringAfter("fun confirm(").substringBefore("private fun openTargetAppOnly(")
        assertTrue("confirm 里不该再自己分发", !confirmBody.contains("when (jump) {"))
        // 1 处是协调器自己的包装函数定义，另外 2 处就是 dispatchJump 的两个分支
        assertEquals(
            "launchAfterClipboardClear 只应在 dispatchJump 的两个分支里被调用",
            3,
            count(text, "launchAfterClipboardClear("),
        )
    }

    @Test
    fun `两条入口都走 dispatchJump`() {
        val text = source() ?: return
        assertTrue("confirm 应走 dispatchJump", text.contains("entry.sourceText, userId, preload)"))
        val launchBody = text.substringAfter("private fun launch(").substringBefore("private fun dispatchJump(")
        assertTrue("直接跳也应走 dispatchJump", launchBody.contains("dispatchJump(context, jump"))
    }

    @Test
    fun `系统链接两路都先查目标 App 在不在该用户下`() {
        val text = source() ?: return
        val dispatch = text.substringAfter("private fun dispatchJump(").substringBefore("private fun postNotification(")
        assertTrue("系统链接分支必须查 isPackageInstalledForUser", dispatch.contains("isPackageInstalledForUser("))
    }

    @Test
    fun `改选候选时不沿用命中那条的预加载`() {
        // Preload 里的 url 和 packageName 是 submit 那一刻按「命中的那条」写死的：
        // 用户从候选页挑了别的应用，还传这份预加载下去，打开的是 A 的页面、记录写成 B。
        val text = source() ?: return
        val confirmBody = text.substringAfter("fun confirm(").substringBefore("private fun openTargetAppOnly(")
        assertTrue(
            "预加载只该在仍走命中那条时复用",
            confirmBody.contains("if (jump === entry.jump) entry.preload else null"),
        )
        assertTrue(
            "改选候选后要把用不上的预加载取消掉，别占着唯一的 WebView 池",
            confirmBody.contains("if (jump !== entry.jump) entry.preload?.cancel()"),
        )
        assertTrue(
            "传给 dispatchJump 的必须是筛过的那份",
            confirmBody.contains("entry.sourceText, userId, preload)"),
        )
    }
}
