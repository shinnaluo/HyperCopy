package io.github.hypercopy

import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleTarget
import io.github.hypercopy.data.rules.RuleTargetType
import io.github.hypercopy.ui.pages.rules.RuleAppCell
import io.github.hypercopy.ui.pages.rules.effectiveFirstTier
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 组标题上那句「首选 xxx」得是真正会生效的那个 App。
 *
 * 历史：标题拿的是第一层全部候选，跟规则启没启用无关。首选那条停用之后实际打开的是第二层，
 * 标题却还写着「首选 云取」——用户点一下跳到别的 App，回头看标题才发现写的是个没启用的。
 */
class GroupHeaderFirstEnabledTest {

    private fun rule(
        name: String,
        packageName: String,
        enabled: Boolean = true,
    ) = RuleConfig(
        name = name,
        enabled = enabled,
        matchRegex = "https?://example\\.com/\\S+",
        parameterRegex = "",
        target = RuleTarget(type = RuleTargetType.Url, template = "\$0", packageName = packageName),
    )

    private fun cell(packageName: String, tier: Int, vararg rules: RuleConfig) =
        RuleAppCell(packageName = packageName, label = packageName, rules = rules.toList(), tier = tier)

    @Test
    fun `停用的首选不算首选`() {
        val cells = listOf(
            cell("com.quark", 1, rule("云取", "com.quark", enabled = false)),
            cell("com.baidu", 2, rule("百度", "com.baidu")),
        )
        assertTrue("首选那条停用了，标题不该再点它的名字", effectiveFirstTier(cells).isEmpty())
    }

    @Test
    fun `首选层里取启用过的那些`() {
        val cells = listOf(
            cell("com.quark", 1, rule("云取", "com.quark", enabled = false)),
            cell("com.quark2", 1, rule("云溪", "com.quark2")),
            cell("com.baidu", 2, rule("百度", "com.baidu")),
        )
        assertEquals(
            listOf("com.quark2"),
            effectiveFirstTier(cells).map { it.packageName },
        )
    }

    @Test
    fun `同一 App 里有一条启用就算这层还活着`() {
        val cells = listOf(
            cell(
                "com.quark",
                1,
                rule("云取 A", "com.quark", enabled = false),
                rule("云取 B", "com.quark"),
            ),
        )
        assertEquals(listOf("com.quark"), effectiveFirstTier(cells).map { it.packageName })
    }

    @Test
    fun `标题不再直接拿整层候选点名`() {
        val file = File("src/main/java/io/github/hypercopy/ui/pages/rules/RuleListSections.kt")
        if (!file.exists()) return
        val source = file.readText()
        assertTrue(
            "组标题的「首选」要走 effectiveFirstTier，别再用原始的第一层列表",
            source.contains("val firstTierCells = effectiveFirstTier(cells)"),
        )
        assertFalse(
            "原始的第一层列表不该再被标题直接引用",
            source.contains("val firstTierCells = cells.filter { it.tier == 1 }"),
        )
    }
}
