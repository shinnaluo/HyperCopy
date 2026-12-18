package io.github.hypercopy.ui.pages.rules

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 合并行整格开关的源码守卫。
 *
 * 合并行里一个「开关」管的是这一格里的全部规则（网盘类常见 9 条）。以前这里是
 * `cell.rules.forEach { setRuleEnabled(it.id, checked) }`：每条都是一次整库读 + 一次全量序列化写盘，
 * 点一下就写 9 遍，还要顺带触发 9 次触发索引同步（每次都让 system_server 重编触发正则）。
 * 批量接口 [io.github.hypercopy.data.rules.RuleRepository.setRulesEnabled] 本来就是为这件事写的：
 * 一次读、一次写、状态没变的条目跳过。
 */
class CellToggleBatchTest {

    private fun source(): String? {
        val file = File("src/main/java/io/github/hypercopy/ui/pages/rules/RulesPageDialogHosts.kt")
        return if (file.exists()) file.readText() else null
    }

    @Test
    fun `整格开关走批量接口`() {
        val text = source() ?: return
        val start = text.indexOf("onToggleCell = {")
        assertTrue("没找到合并行整格开关的接线", start >= 0)
        val end = text.indexOf("},", start).let { if (it < 0) text.length else it }
        val block = text.substring(start, end)
        assertTrue("整格开关应调 setRulesEnabled 一次写完", block.contains("setRulesEnabled("))
    }

    @Test
    fun `整格开关不再逐条调用 setRuleEnabled`() {
        val text = source() ?: return
        assertFalse(
            "又在整格开关里逐条写盘了",
            text.contains("cell.rules.forEach { wiring.repository.setRuleEnabled"),
        )
    }
}
