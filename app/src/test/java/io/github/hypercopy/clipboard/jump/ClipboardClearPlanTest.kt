package io.github.hypercopy.clipboard.jump

import org.junit.Assert.assertEquals
import org.junit.Test

class ClipboardClearPlanTest {

    @Test
    fun `LSPosed 模式先发广播，兜底留给 App 自己清`() {
        assertEquals(
            listOf(ClipboardClearPath.Lsposed, ClipboardClearPath.AppFallback),
            planClipboardClear(lsposedMode = true, shizukuMode = false, launching = true),
        )
    }

    @Test
    fun `Shizuku 模式在真正跳转时才借前台那一下`() {
        assertEquals(
            listOf(ClipboardClearPath.ShizukuForeground, ClipboardClearPath.AppFallback),
            planClipboardClear(lsposedMode = false, shizukuMode = true, launching = true),
        )
    }

    @Test
    fun `单纯清空没有前台可借，不走 Shizuku`() {
        assertEquals(
            listOf(ClipboardClearPath.AppFallback),
            planClipboardClear(lsposedMode = false, shizukuMode = true, launching = false),
        )
    }

    @Test
    fun `两种特权都没有时只剩 App 侧，且不会是空的`() {
        assertEquals(
            listOf(ClipboardClearPath.AppFallback),
            planClipboardClear(lsposedMode = false, shizukuMode = false, launching = true),
        )
    }
}