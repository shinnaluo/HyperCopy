package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 规则行的引导线几何收成了四个具名常量。
 *
 * 原来 `drawBehind` 里是裸的 5 / 8 / 2 / 1 / 16（高度减两倍 8）：改缩进步长时很容易只改一处，
 * 线就跑到文字左边或者压到行外。这里守两件事——常量在位，绘制块里不再出现裸 dp 数字。
 */
class RuleGuideGeometryTest {

    private val source: String by lazy {
        val file = File("src/main/java/io/github/hypercopy/ui/components/RuleRows.kt")
        if (file.exists()) file.readText() else ""
    }

    @Test
    fun 引导线几何有具名常量() {
        assertTrue(source.isNotEmpty())
        listOf(
            "TocGuideInset",
            "TocGuideWidth",
            "TocGuideCorner",
            "TocGuideVerticalInset",
        ).forEach { name ->
            assertTrue("缺少常量 $name", source.contains("private val $name ="))
        }
    }

    @Test
    fun `绘制块里没有裸 dp 数字`() {
        val start = source.indexOf("drawBehind {")
        assertTrue("找不到 drawBehind 块", start >= 0)
        // 只取块开头往后十来行，别去猜哪一个是块的结尾（参数里有 lambda）
        val block = source.substring(start).lines().take(14).joinToString("\n")
        assertTrue(block.contains("TocGuideInset.toPx()"))
        assertTrue(block.contains("TocGuideVerticalInset.toPx()"))
        assertTrue(block.contains("TocGuideWidth.toPx()"))
        val bare = Regex("""\b\d+\.dp\b""").findAll(block).map { it.value }.toList()
        assertTrue("绘制块里还有裸 dp：$bare", bare.isEmpty())
    }
}
