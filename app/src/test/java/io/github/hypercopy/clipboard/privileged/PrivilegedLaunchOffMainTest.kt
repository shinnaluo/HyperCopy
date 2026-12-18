package io.github.hypercopy.clipboard.privileged

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 特权启动会 fork 一个 shell 并等它退出（超时上限 5 秒），不能从主线程发起。
 *
 * `RootActivityLauncher` / `ShizukuActivityLauncher` 都是同步返回布尔值的：它们内部一定得
 * `waitFor`，调用点跑在主线程就等于界面僵住最多 5 秒。这两处是「用户点一下」直接进来的路，
 * 必须先在后台线程发起。
 */
class PrivilegedLaunchOffMainTest {

    private fun body(source: String, signature: String): String {
        val start = source.indexOf(signature)
        if (start < 0) return ""
        val end = source.indexOf("\n    }", start)
        return if (end < 0) source.substring(start) else source.substring(start, end)
    }

    @Test
    fun `打不开链接时的兜底拉起要在后台`() {
        val file = File("src/main/java/io/github/hypercopy/clipboard/jump/PendingJumpCoordinator.kt")
        if (!file.exists()) return
        val body = body(file.readText(), "private fun openTargetAppOnly(")
        assertTrue("找不到 openTargetAppOnly，源码结构变了要同步这条测试", body.isNotEmpty())
        assertTrue(
            "openTargetAppOnly 里 openApp 会等 shell，必须放进 AppIoScope 再调用",
            body.contains("AppIoScope.launch"),
        )
    }

    @Test
    fun `规则页的测试跳转要在后台`() {
        val file = File("src/main/java/io/github/hypercopy/ui/pages/rules/RuleEditorPage.kt")
        if (!file.exists()) return
        val source = file.readText()
        val call = source.indexOf("ActivityLaunchStrategy.launch(")
        assertTrue("找不到测试跳转的调用点", call > 0)
        val window = source.substring((call - 400).coerceAtLeast(0), call)
        assertTrue(
            "规则页「测试跳转」按钮不能直接在主线程调 ActivityLaunchStrategy.launch，先 AppIoScope.launch",
            window.contains("AppIoScope.launch"),
        )
    }
}
