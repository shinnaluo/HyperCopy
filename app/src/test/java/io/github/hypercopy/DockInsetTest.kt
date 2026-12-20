package io.github.hypercopy

import androidx.compose.ui.unit.dp
import io.github.hypercopy.ui.framework.DockContentGap
import io.github.hypercopy.ui.framework.DockHeight
import io.github.hypercopy.ui.framework.DockInset
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 底部 Dock 的占位。
 *
 * `DockInset` 以前是一个裸的 `96.dp`，和 `AppDock` 里的上下留白 + `DockHeight` 只靠注释对齐。
 * 这几条钉住三件事：它等于 Dock 的实际占位之和、算出来的数还是 96（不能顺手改视觉）、
 * `AppDock` 用的确实是这几个常量（不是自己又写了一遍 8/12）。
 */
class DockInsetTest {

    @Test
    fun `留白等于 Dock 实际占位之和`() {
        assertEquals(SpacingSm + DockHeight + SpacingMd + DockContentGap, DockInset)
    }

    @Test
    fun `数值仍是 96 不带视觉变化`() {
        assertEquals(96f, DockInset.value, 0.001f)
        assertEquals(14f, DockContentGap.value, 0.001f)
    }

    @Test
    fun `AppDock 用的也是这几个常量`() {
        val source = File("src/main/java/io/github/hypercopy/ui/framework/AppDock.kt").readText()
        assertTrue(
            "AppDock 的上下留白必须用 SpacingSm / SpacingMd，否则 DockInset 的加法就失真了",
            source.contains("padding(start = SpacingLg, end = SpacingLg, top = SpacingSm, bottom = SpacingMd)"),
        )
        assertTrue("AppDock 的高度必须用 DockHeight", source.contains(".height(DockHeight)"))
        assertTrue("不该再出现裸的 96.dp", !source.contains(".dp") || !source.contains("96.dp"))
    }
}
