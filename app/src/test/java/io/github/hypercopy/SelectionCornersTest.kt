package io.github.hypercopy

import io.github.hypercopy.ui.pages.rules.SelectionCorners
import io.github.hypercopy.ui.pages.rules.selectionCorners
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 连续选中的几行要拼成一个圆角矩形。
 *
 * 分组视图里「一个 App + 它展开的几条规则」经常整段一起选中。每行各自带 12dp 圆角时，
 * 接缝处上下两个圆角挤在一起会排出一串小凹口，蓝色选中块看起来像被咬过。
 * 只有整段的首行留上圆角、末行留下圆角，中间的行削平，整段才是一个干净的圆角矩形。
 */
class SelectionCornersTest {

    @Test
    fun `单独一条选中 两头都是圆的`() {
        assertEquals(SelectionCorners(top = true, bottom = true), selectionCorners(false, false))
    }

    @Test
    fun `连着下一条时下角削平`() {
        assertEquals(SelectionCorners(top = true, bottom = false), selectionCorners(false, true))
    }

    @Test
    fun `上一条也选中时上角削平`() {
        assertEquals(SelectionCorners(top = false, bottom = true), selectionCorners(true, false))
    }

    @Test
    fun `夹在中间的行两头都削平`() {
        assertEquals(SelectionCorners(top = false, bottom = false), selectionCorners(true, true))
    }

    @Test
    fun `合并行与子行都按实际选中情况取角`() {
        val parts = File("src/main/java/io/github/hypercopy/ui/pages/rules/RulePageParts.kt").let {
            if (it.exists()) it.readText() else ""
        }
        if (parts.isEmpty()) return
        // 合并行自己永远是这段的第一行，下角由「展开且第一条子规则也选中」决定
        assertTrue(parts.contains("selectedBottomRounded = !(expanded && childSelected.firstOrNull() == true)"))
        // 子行按「上一条 / 下一条」取角，不能写死 true
        assertTrue(parts.contains("previousSelected = if (index == 0) selectedCount > 0 else childSelected[index - 1]"))
        assertTrue(parts.contains("nextSelected = childSelected.getOrNull(index + 1) ?: false"))
    }
}
