package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 卡片与卡片之间的竖向间隔只有一套刻度。
 *
 * 规则页的「组」是一张张卡片，组间间距原来写的是 `10.dp`——既不是 `SpacingSm`(8)
 * 也不是 `SpacingMd`(12)，全 App 就这一处。首页、记录页、应用列表的卡片间隔都是
 * 12dp，所以从首页滑到规则页会觉得「卡与卡之间忽然挤了一点」。
 *
 * 这里同时守两件事：规则页组间走 `SpacingMd`；界面层不再出现「卡片间距」这类裸数值。
 * 诊断页那 4dp 是紧凑流水账，走的是 `SpacingXs`，不在此列。
 */
class CardGapScaleTest {

    private fun source(path: String): String? = File(path).takeIf { it.exists() }?.readText()

    @Test
    fun `规则页组间间隔走统一刻度`() {
        val list = source("src/main/java/io/github/hypercopy/ui/pages/rules/RuleListSections.kt") ?: return
        assertTrue(
            "组间间距要走 SpacingMd，不要再写裸 dp",
            list.contains(".padding(top = if (groupIndex > 0) SpacingMd else 0.dp)"),
        )
    }

    @Test
    fun `卡片列表的竖向间隔不再出现裸 10dp`() {
        val root = File("src/main/java/io/github/hypercopy/ui/pages")
        if (!root.exists()) return
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { it.readText().contains("10.dp") }
            .map { it.name }
            .toList()
        assertTrue("卡片间隔请用 SpacingSm / SpacingMd：$offenders", offenders.isEmpty())
    }
}
