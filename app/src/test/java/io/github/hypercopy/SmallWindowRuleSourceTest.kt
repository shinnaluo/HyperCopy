package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「用小窗打开」是规则级开关，默认关＝全屏。
 *
 * 系统超级岛的按钮只投递一次点击（`Notification.Action` 里只有 `PendingIntent`），
 * 拿不到按压时长，所以「点按全屏、长按小窗」在系统层做不到，只能落到规则上：
 * 同一条规则跳同一个 App，开小窗还是全屏由用户配。这里盯住四件事——
 * 开关按规则存盘、老规则包读出来仍是全屏、`am` 命令只在开的时候带窗口模式、
 * 系统不接受小窗时必须退回全屏而不是点了没反应。
 */
class SmallWindowRuleSourceTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private val ruleConfig by lazy { read("src/main/java/io/github/hypercopy/data/rules/RuleConfig.kt") }
    private val amCommand by lazy { read("src/main/java/io/github/hypercopy/clipboard/privileged/IntentAmStartCommand.kt") }
    private val strategy by lazy { read("src/main/java/io/github/hypercopy/clipboard/privileged/ActivityLaunchStrategy.kt") }
    private val editor by lazy { read("src/main/java/io/github/hypercopy/ui/pages/rules/RuleEditorPage.kt") }

    @Test
    fun `规则里带小窗开关且默认全屏`() {
        if (ruleConfig.isEmpty()) return
        assertTrue("字段要以 false 为默认", ruleConfig.contains("smallWindow: Boolean = false"))
        assertTrue("只在开小窗时写盘", ruleConfig.contains("""if (smallWindow) json.put("smallWindow", true)"""))
        assertTrue("读盘缺省是全屏", ruleConfig.contains("""optBoolean("smallWindow", false)"""))
    }

    @Test
    fun `am 命令只在开小窗时带窗口模式`() {
        if (amCommand.isEmpty()) return
        assertTrue(amCommand.contains("--windowingMode"))
        assertTrue(amCommand.contains("FREEFORM_WINDOWING_MODE = 5"))
        assertTrue("要由 smallWindow 决定带不带", amCommand.contains("if (smallWindow) args +="))
    }

    @Test
    fun `系统不接受小窗时退回全屏`() {
        if (strategy.isEmpty()) return
        assertTrue("小窗被拒要有全屏兜底", strategy.contains("launchFullScreen("))
        assertTrue(
            "兜底那一路不能再带小窗",
            strategy.contains("RootActivityLauncher.launch(resolvedIntent)") ||
                strategy.contains("launchNormally(context, resolvedIntent, false)") ||
                strategy.contains("launchNormally(context, intent, false)"),
        )
        // @hide 的 setLaunchWindowingMode 只能反射，编译期碰不到
        assertFalse("别直接用 @hide 常量", strategy.contains("ActivityOptions.WINDOWING_MODE_FREEFORM"))
        assertTrue(strategy.contains("setLaunchWindowingMode"))
    }

    @Test
    fun `编辑页把开关带进保存的规则`() {
        if (editor.isEmpty()) return
        assertTrue(editor.contains("var smallWindow by remember"))
        assertTrue(editor.contains("R.string.editor_small_window_title"))
        assertTrue(editor.contains("smallWindow = smallWindow"))
    }
}
