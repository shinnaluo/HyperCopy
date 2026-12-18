package io.github.hypercopy

import io.github.hypercopy.data.rules.RuleActionMode
import io.github.hypercopy.data.rules.RuleCategory
import io.github.hypercopy.data.rules.normalizedActionMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「WebView 解析一跳」只对链接类成立，读写两侧必须用同一套判断。
 *
 * 以前这条规矩只写在编辑页保存那一处：规则包 / 备份导入 / 老数据里带着「文本类 + WebView」时，
 * 运行时按 actionMode 真的去 WebView 加载一段普通文字，而编辑页打开显示「直接打开」。
 */
class ActionModeNormalizeTest {

    @Test
    fun `链接类保留 WebView 解析`() {
        assertEquals(
            RuleActionMode.WebViewResolveAndOpen,
            normalizedActionMode(RuleCategory.Link, RuleActionMode.WebViewResolveAndOpen),
        )
    }

    @Test
    fun `非链接类一律落回直接打开`() {
        for (category in listOf(RuleCategory.Text, RuleCategory.Address, RuleCategory.Express)) {
            assertEquals(
                RuleActionMode.DirectOpen,
                normalizedActionMode(category, RuleActionMode.WebViewResolveAndOpen),
            )
        }
    }

    @Test
    fun `链接类的其它模式不受影响`() {
        assertEquals(
            RuleActionMode.ParseAndOpen,
            normalizedActionMode(RuleCategory.Link, RuleActionMode.ParseAndOpen),
        )
    }

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    @Test
    fun `读取与保存共用同一个判断`() {
        val config = read("src/main/java/io/github/hypercopy/data/rules/RuleConfig.kt")
        if (config.isEmpty()) return
        val fromJson = config.substringAfter("fun ruleConfigFromJson(", "").substringBefore("private fun JSONObject.optStringArray")
        assertTrue("读取侧也要归一", fromJson.contains("normalizedActionMode("))

        val editor = read("src/main/java/io/github/hypercopy/ui/pages/rules/RuleEditorPage.kt")
        if (editor.isEmpty()) return
        assertTrue("保存侧走同一个函数", editor.contains("normalizedActionMode(category, actionMode)"))
        assertFalse("不该再各写一份三元判断", editor.contains("if (category == RuleCategory.Link) actionMode else"))
    }
}
