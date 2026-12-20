package io.github.hypercopy

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * `minSdk = 33` 下恒真的版本分支守卫。
 *
 * 这类分支的害处不是占几行——是读代码的人会以为「还有更老的系统要照顾」，于是每次改
 * 这几处都要顺着想一遍不存在的场景；被 `@Suppress("DEPRECATION")` 压着的旧重载也是
 * 同样的误导。真需要按版本分叉时只有一处例外：`UPSIDE_DOWN_CAKE`(34) 在 33 的设备上确实为假。
 */
class DeadVersionBranchTest {

    private val root = File("src/main/java/io/github/hypercopy")

    private fun read(rel: String): String = File(root, rel).let { if (it.exists()) it.readText() else "" }

    private fun stripped(text: String): String = text
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("//[^\\n]*"), "")

    @Test
    fun `恒真的版本分支已经清完`() {
        val dead = listOf("TIRAMISU", "VERSION_CODES.P")
        val offenders = mutableListOf<String>()
        root.walkTopDown().filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".java")) }
            .forEach { file ->
                val body = stripped(file.readText())
                if (dead.any { body.contains("Build.VERSION.SDK_INT >= Build.VERSION_CODES.$it") }) {
                    offenders += file.relativeTo(root).path
                }
            }
        assertTrue("还有恒真的版本分支：$offenders", offenders.isEmpty())
    }

    @Test
    fun `带 flags 的查询重载是唯一写法`() {
        // 旧重载被删干净后，这几处不该再出现 0 参数的 queryIntentActivities
        listOf(
            "clipboard/handling/SystemLinkHandler.kt",
            "ui/components/AppActivityPickerDialog.kt",
            "ui/components/PackagePickerDialog.kt",
            "ui/pages/app-list/AppListPage.kt",
        ).forEach { rel ->
            val body = stripped(read(rel))
            assertTrue("$rel 又用了旧的 queryIntentActivities 重载", !body.contains("queryIntentActivities(intent, 0)"))
            assertTrue("$rel 又用了旧的 queryIntentActivities 重载", !body.contains("queryIntentActivities(launcher, 0)"))
            assertTrue("$rel 又用了旧的 queryIntentActivities 重载", !body.contains("queryIntentActivities(launcherIntent, 0)"))
        }
        assertTrue(
            "SystemLinkHandler 应改用 ResolveInfoFlags",
            stripped(read("clipboard/handling/SystemLinkHandler.kt")).contains("ResolveInfoFlags.of("),
        )
    }

    @Test
    fun `清剪贴板不再留 API 28 兜底`() {
        val body = stripped(read("hook/HookEntry.java"))
        assertTrue("clearPrimaryClip 的旧兜底分支又回来了", !body.contains("VERSION_CODES.P"))
        assertTrue("应直接 clearPrimaryClip()", body.contains("clipboard.clearPrimaryClip();"))
    }

    @Test
    fun `注册广播必须带导出标志`() {
        val body = stripped(read("mail/MailCodeNotificationListener.kt"))
        assertTrue("RECEIVER_NOT_EXPORTED 丢了", body.contains("Context.RECEIVER_NOT_EXPORTED"))
        assertTrue("又出现了不带标志的注册", !body.contains("registerReceiver(receiver, filter)\n"))
    }
}
