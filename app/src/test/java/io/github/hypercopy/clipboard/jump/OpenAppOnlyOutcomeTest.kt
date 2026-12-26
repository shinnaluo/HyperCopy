package io.github.hypercopy.clipboard.jump

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「目标应用不认这类链接，只把 App 拉起来」这条兜底，记录要等真的拉起来再写。
 *
 * 以前是先落库成 `open_app_only`（记录页显示「已打开应用 · 目标不认这类链接」，尾部给的是
 * 「浏览器打开」），再去调 `openApp`。App 因为冻结、被卸载、用户号不对而没起来时，
 * 记录里照样写着「已经帮你把应用打开了」——用户点开记录只会觉得这条记录在说谎，
 * 而真正该给的是「没启动起来 + 重试」。
 *
 * `org.json` 在单测里是空实现，落库那一层没法直接跑，所以这里守的是源码接线。
 */
class OpenAppOnlyOutcomeTest {

    private val path = "src/main/java/io/github/hypercopy/clipboard/jump/PendingJumpCoordinator.kt"

    private fun source(): String? = File(path).takeIf { it.exists() }?.readText()

    @Test
    fun `预检不过的分支不再提前写死只打开了应用`() {
        val text = source() ?: return
        val dispatch = text.substringAfter("private fun dispatchJump(").substringBefore("private fun postNotification(")
        val branch = dispatch
            .substringAfter("is PendingJump.IntentJump ->")
            .substringBefore("is PendingJump.WebViewJump ->")
        assertTrue("预检不过应当交给 openTargetAppOnly 处理", branch.contains("openTargetAppOnly(context, jump, userId)"))
        assertTrue("分发这一段不该自己落库，结果由 openTargetAppOnly 按真实启动情况写", !branch.contains("recordJump("))
    }

    @Test
    fun `全仓不许再有无条件记成只打开了应用`() {
        val text = source() ?: return
        assertTrue(
            "openAppOnly 只能来自 openApp 的返回值，不能再有写死的 true",
            !text.contains("openAppOnly = true"),
        )
    }

    @Test
    fun `兜底记录用的是 openApp 的真实结果`() {
        val text = source() ?: return
        val body = text.substringAfter("private fun openTargetAppOnly(").substringBefore("private fun expire(")
        assertTrue("找不到 openTargetAppOnly，源码结构变了要同步这条测试", body.isNotEmpty())
        val openAt = body.indexOf("val opened = ActivityLaunchStrategy.openApp(")
        val recordAt = body.indexOf("recordJump(context, jump, launched = opened, openAppOnly = opened)")
        assertTrue("必须先拿到 openApp 的结果", openAt >= 0)
        assertTrue("起来了才是「只打开了应用」，起不来要记成失败", recordAt >= 0)
        assertTrue("记录要写在 openApp 之后，别在启动前就下结论", recordAt > openAt)
        assertEquals("启动结果只该读一次", 1, Regex(Regex.escape("ActivityLaunchStrategy.openApp(")).findAll(body).count())
    }
}
