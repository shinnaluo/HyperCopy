package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 拖拽位移的公式只有一份。
 *
 * 以前 `RuleDragState.offsetFor` 和列表渲染里各写了一遍「手指位移 − 已让出高度」：页面那行才是
 * 真在跑的，state 上那个只剩单测在调——改一处忘另一处，单测还是绿的，真机却偏了。
 * 现在公式收到顶层 `dragOffsetY`，两边都调它。
 */
class DragOffsetSingleSourceTest {

    private val statePath = "src/main/java/io/github/hypercopy/ui/pages/rules/RuleDragState.kt"
    private val sectionsPath = "src/main/java/io/github/hypercopy/ui/pages/rules/RuleListSections.kt"

    private fun read(path: String): String? {
        val file = File(path)
        return if (file.exists()) file.readText() else null
    }

    private fun mainSources(): String {
        val root = File("src/main/java")
        if (!root.exists()) return ""
        return root.walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .joinToString("\n") { it.readText() }
    }

    @Test
    fun `状态对象上那个只有测试在调的位移方法已经删掉`() {
        val text = read(statePath) ?: return
        assertTrue("RuleDragState 里不该再有 offsetFor，它只有单测在调", !text.contains("fun offsetFor("))
        assertTrue("公式要留在顶层 dragOffsetY 里", text.contains("internal fun dragOffsetY("))
    }

    @Test
    fun `列表渲染走共享公式而不是自己算一遍`() {
        val text = read(sectionsPath) ?: return
        val lines = text.lines()
        val row = lines.firstOrNull { it.contains("dragOffsetY =") }
        assertTrue("找不到 RuleCard 的 dragOffsetY 赋值", row != null)
        assertTrue("这一行要调共享的 dragOffsetY", row!!.contains("dragOffsetY("))
        assertTrue("不该再内联一遍减法", !row.contains("dragTotalOffsetY - dragMovedPx"))
    }

    @Test
    fun `主源码里再没有第二处内联这对方参数`() {
        val text = mainSources()
        if (text.isBlank()) return
        // 页面那层拿到的就是 dragTotalOffsetY / dragMovedPx：这两个名字凑在一起做减法，只可能是
        // 又内联了一遍公式（RuleDragState.drag 里算的是它自己字段的 `totalOffsetY - movedPx`）
        assertEquals("位移公式不该有第二份", 0, Regex("dragTotalOffsetY - dragMovedPx").findAll(text).count())
    }
}
