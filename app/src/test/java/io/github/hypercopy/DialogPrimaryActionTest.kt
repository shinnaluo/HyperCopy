package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 弹窗里的「主操作」要显色，别和其它按钮一个样。
 *
 * 同一件事在本项目里已经有两种做法：分组重命名的「保存」是主色，而关键词/正则那个通用输入弹窗
 * 的「保存」是默认色——同样是「确认输入」，一处看得出来一处看不出来。危险操作另有约定，用
 * `StatusColors.Danger`（删除、清空），所以这里只要求「保存/确认」这类按钮必须带 `colors =`，
 * 至于是主色还是危险色交给业务判断。
 */
class DialogPrimaryActionTest {

    private val files = listOf(
        "src/main/java/io/github/hypercopy/ui/components/SmsCodeDialogs.kt",
        "src/main/java/io/github/hypercopy/ui/pages/rules/GroupManageDialog.kt",
        "src/main/java/io/github/hypercopy/ui/pages/rules/RuleCreateDialogs.kt",
        "src/main/java/io/github/hypercopy/ui/pages/rules/RulesDialogs.kt",
    )

    private fun source(path: String): String? = File(path).takeIf { it.exists() }?.readText()

    /** 按 `TextButton(` 切块，取每个按钮自己的参数区，避免断言跨按钮串味。 */
    private fun buttonBlocks(text: String): List<String> =
        text.split("TextButton(").drop(1)

    @Test
    fun `保存与确认按钮都要带语义色`() {
        val markers = listOf(
            "R.string.action_save)",
            "R.string.action_confirm)",
            "R.string.rule_dialog_import_confirm_action)",
        )
        var checked = 0
        files.forEach { path ->
            val text = source(path) ?: return@forEach
            buttonBlocks(text).forEach { block ->
                if (markers.none { block.contains(it) }) return@forEach
                checked++
                assertTrue(
                    "$path 的「保存/确认」按钮没有 colors：$block",
                    block.contains("colors = "),
                )
            }
        }
        assertTrue("没扫到任何保存/确认按钮，断言失效了", checked >= 3)
    }

    @Test
    fun `通用输入弹窗的保存按钮走主色`() {
        val text = source("src/main/java/io/github/hypercopy/ui/components/SmsCodeDialogs.kt") ?: return
        assertTrue(
            "TextButton 的主色来自 ButtonDefaults，要先导入",
            text.contains("import top.yukonga.miuix.kmp.basic.ButtonDefaults"),
        )
        val save = buttonBlocks(text).first { it.contains("R.string.action_save)") }
        assertTrue(
            "关键词/正则/分组名这类确认输入和分组重命名的「保存」要一致，都用主色",
            save.contains("ButtonDefaults.textButtonColorsPrimary()"),
        )
    }
}
