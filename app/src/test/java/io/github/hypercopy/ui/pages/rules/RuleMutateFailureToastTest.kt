package io.github.hypercopy.ui.pages.rules

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 规则改动写盘失败时必须出声。
 *
 * `mutateRulesFor` 的 `onError` 默认值原来是空实现，于是「批量换应用」「删除 / 清空规则」
 * 「点格子设首选应用」这几个入口写盘失败就彻底安静：列表回读成旧值，用户看到的是「点了没反应」，
 * 只能再点一遍。同一条工具条上的「移动分组」「批量启停」却会报「保存失败」——同一类失败两种反馈，
 * 差别只在于当初写入口时有没有顺手传一个 onError。
 *
 * 现在默认值改成 null，实现里兜底一句「保存失败」：想给专门话术的入口仍传自己的 handler。
 * 界面逻辑在 Compose 里跑不起来，这里按源码形状钉住接线（同 RuleImportNothingSourceTest 的做法）。
 */
class RuleMutateFailureToastTest {

    private fun sourceOf(path: String): String? =
        File("src/main/java/io/github/hypercopy/$path")
            .takeIf { it.exists() }
            ?.readText()
            ?.replace(Regex("""/\*.*?\*/"""), "")
            ?.replace(Regex("""//[^\n]*"""), "")
            ?.replace(Regex("""\s+"""), "")

    private fun stringsZh(): String? =
        File("src/main/res/values/strings.xml").takeIf { it.exists() }?.readText()

    private fun stringsEn(): String? =
        File("src/main/res/values-en/strings.xml").takeIf { it.exists() }?.readText()

    @Test
    fun 入口不再有空的失败处理器() {
        val mutator = sourceOf("ui/pages/rules/RuleImportFlow.kt") ?: return
        // 默认值必须是 null（= 交给实现兜底），不能是空实现（= 静默吞掉）
        assertTrue(
            "RuleMutator.mutateFor 的 onError 默认值应该交给实现兜底",
            mutator.contains("onError:((Throwable)->Unit)?=null"),
        )
        assertFalse(
            "onError 默认值是空实现的话，写盘失败就没人知道了",
            mutator.contains("onError:(Throwable)->Unit={}"),
        )
    }

    @Test
    fun 页面里兜底成保存失败提示() {
        val page = sourceOf("ui/pages/rules/RulesPage.kt") ?: return
        assertTrue(
            "mutateRulesFor 在调用方没给 handler 时要弹「保存失败」",
            page.contains("(onError?:{context.toast(R.string.rule_toast_save_failed)})(it)"),
        )
        assertTrue(
            "页面自己的 mutateRulesFor 也不该再用空实现当默认值",
            !page.contains("onError:(Throwable)->Unit={}"),
        )
    }

    @Test
    fun 曾经静默的四个入口都不再传空处理器() {
        // 批量换应用 / 整组换应用 / 设首选应用：都不传 onError，靠上面的兜底
        val hosts = sourceOf("ui/pages/rules/RulesPageDialogHosts.kt") ?: return
        assertFalse("别再用空 handler 把失败吞掉", hosts.contains("onError={}"))
        // 删除 / 清空 / 清理停用：同样不传，写盘失败现在会报「保存失败」，
        // 而不是关掉弹窗、清掉选中项、什么也不说
        val clear = sourceOf("ui/pages/rules/RuleClearDialogs.kt") ?: return
        assertFalse("删除/清空路径也别吞失败", clear.contains("onError={}"))
        // 真正的成功回执照旧只在 after 里：失败时不能弹「已删除 N 条」
        assertEquals(
            "三处删除/清空都要走 mutateFor 的 after 回执",
            3,
            Regex("""mutator\.mutateFor\(""").findAll(clear).count(),
        )
    }

    @Test
    fun 兜底文案中英文都在() {
        val zh = stringsZh() ?: return
        val en = stringsEn() ?: return
        listOf(zh, en).forEach { text ->
            assertTrue(
                "rule_toast_save_failed 必须存在，兜底提示靠它",
                text.contains("""<string name="rule_toast_save_failed">"""),
            )
        }
    }
}
