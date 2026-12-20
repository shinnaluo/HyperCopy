package io.github.hypercopy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 守住「模块和被 hook 的进程用的是同一份 prefs」这件事。
 *
 * 复制直达的状态、调用痕、日志级别全在 remote prefs 里，而这套东西有两个隐式前提：
 *
 * ① 清单里必须声明 `xposedsharedprefs`。没有它，每个进程里调 `getRemotePreferences`
 * 都会抛，而我们的调用点全是 `runCatching` / `try-catch`，于是「读不到」和「hook 没挂上」
 * 在界面上完全一样——诊断页永远写「没接管」，「系统已经调用过」那一行永远不出现。
 * 这类缺失不会编译报错、不会运行报错，只能靠清单里钉一条测试看住。
 *
 * ② prefs 名只有一处定义。App 侧按 `Config.PREFS_NAME` 写、hook 侧按同一个名字读，
 * 名字一旦在某个文件里被写成字面量、之后改了常量，两边就各读各的——症状和①一模一样。
 */
class RemotePrefsSourceTest {

    private val manifest = File("src/main/AndroidManifest.xml").readText()

    @Test
    fun `清单里必须声明 xposedsharedprefs，否则 remote prefs 全线不可用`() {
        val declares = Regex("""<meta-data[^>]*android:name="xposedsharedprefs"[^>]*android:value="true"[^>]*/>""")
            .containsMatchIn(manifest)
        assertTrue("AndroidManifest.xml 缺 xposedsharedprefs，getRemotePreferences 会全程抛异常", declares)
    }

    @Test
    fun `hook 要读的跳转方式必须同步落盘，不能 apply`() {
        val source = File("src/main/java/io/github/hypercopy/data/settings/SettingsRepository.kt").readText()
        // 函数体跨行，`.` 必须能跨行匹配
        val setter = Regex("""fun persistJumpNotificationMode\(value: String\) \{.*?\n    \}""", RegexOption.DOT_MATCHES_ALL)
            .find(source)?.value
            ?: error("没找到 persistJumpNotificationMode，测试该跟着改了")
        assertTrue(
            "hook 在 aicr 进程里按文件读这个键，apply() 的异步落盘会让它读到旧值：" + setter,
            setter.contains("edit(commit = true)"),
        )
    }

    @Test
    fun `注释里不许再写「本应用没有跨进程直读 prefs」`() {
        val source = File("src/main/java/io/github/hypercopy/data/settings/SettingsRepository.kt").readText()
        assertTrue(
            "hook 进程通过 remote prefs 读同一个文件，这句结论已经过期",
            !source.contains("本应用没有跨进程直读 prefs 的地方"),
        )
    }

    @Test
    fun `prefs 名只在 Config 里写一次`() {
        val owners = File("src/main/java").walkTopDown()
            .filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".java")) }
            .filter { it.readText().contains("\"${Config.PREFS_NAME}\"") }
            .map { it.name }
            .toList()
        assertEquals("prefs 名被写成了字面量，App 与 hook 会各读各的", listOf("Config.kt"), owners)
    }
}
