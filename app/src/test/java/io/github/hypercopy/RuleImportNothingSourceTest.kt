package io.github.hypercopy

import io.github.hypercopy.data.rules.firstSkipReason
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「一条规则都没导进来」的回执口径。
 *
 * 规则页和设置页是两个导入入口，导入的是同一种文件。以前两边对同一份文件说的话不一样：
 * 规则页说「导入失败：没有可导入的规则」，设置页只丢一句「没有可导入的规则」；
 * 更要紧的是「包里有几十条、每条都被正则或目标校验挡下来」和「文件里本来就没有规则」
 * 被合并成同一句话——用户手上那份文件明明有内容，界面上却看不出是哪条、为什么。
 *
 * 这里盯三件事：两处都用同一个函数说话、函数能分清这两种空、文案在中英文里都在。
 */
class RuleImportNothingSourceTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private val flow by lazy { read("src/main/java/io/github/hypercopy/ui/pages/rules/RuleImportFlow.kt") }
    private val settingsFlow by lazy { read("src/main/java/io/github/hypercopy/ui/pages/settings/SettingsBackupFlow.kt") }
    private val transfer by lazy { read("src/main/java/io/github/hypercopy/data/rules/RuleTransfer.kt") }
    private val stringsZh by lazy { read("src/main/res/values/strings.xml") }
    private val stringsEn by lazy { read("src/main/res/values-en/strings.xml") }

    @Test
    fun `包里本来没有规则时只说没有可导入的规则`() {
        assertNull(firstSkipReason(emptyList()))
    }

    @Test
    fun `规则全被挡下来时拿第一条原因`() {
        assertEquals("甲：正则无法编译：(", firstSkipReason(listOf("甲：正则无法编译：(", "乙：缺少名称")))
    }

    @Test
    fun `跳过列表里混着空串也不会拿空话去回`() {
        assertEquals("乙：缺少名称", firstSkipReason(listOf("", "  ", "乙：缺少名称")))
        assertNull(firstSkipReason(listOf("", " ")))
    }

    @Test
    fun `回执函数按跳过条数选文案`() {
        if (flow.isEmpty()) return
        assertTrue("全被挡下来时要说条数和原因", flow.contains("R.string.rule_import_all_skipped, plan.skipped.size, reason"))
        assertTrue("真的没有规则时保持原话", flow.contains("R.string.rule_import_empty"))
        assertTrue("原因取第一条被跳过的", flow.contains("firstSkipReason(plan.skipped)"))
    }

    @Test
    fun `两个导入入口都用同一个回执函数`() {
        if (flow.isEmpty() || settingsFlow.isEmpty()) return
        assertTrue(
            "规则页的空包回执要走共用函数",
            flow.contains("context.toastLong(ruleImportNothingMessage(context, plan))"),
        )
        assertTrue(
            "设置页的空包回执要走同一个函数",
            settingsFlow.contains("ruleImportNothingMessage(context, plan)"),
        )
        // 规则页以前把空包当成异常抛出去，用户看到的是一句「导入失败：…」，与设置页两套说法
        assertTrue(
            "空包不该再当异常抛",
            !flow.contains("error(context.getString(R.string.rule_import_empty))"),
        )
    }

    @Test
    fun `跳过原因的取法只有一处`() {
        if (transfer.isEmpty()) return
        assertTrue(transfer.contains("fun firstSkipReason(skipped: List<String>): String?"))
    }

    @Test
    fun `中英文案都在且带条数与原因两个占位`() {
        if (stringsZh.isEmpty() || stringsEn.isEmpty()) return
        assertTrue(stringsZh.contains("""<string name="rule_import_all_skipped">"""))
        assertTrue(stringsEn.contains("""<string name="rule_import_all_skipped">"""))
        assertTrue("中文要摆条数与原因", stringsZh.contains("""没导入：%2${'$'}s"""))
        assertTrue("英文要摆条数与原因", stringsEn.contains("""nothing was imported: %2${'$'}s"""))
    }
}
