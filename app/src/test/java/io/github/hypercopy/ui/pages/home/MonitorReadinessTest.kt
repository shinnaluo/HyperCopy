package io.github.hypercopy.ui.pages.home

import io.github.hypercopy.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 首页顶卡「工作中」的判定：授权 + 模块连着，两条缺一不可。
 *
 * 原来 Shizuku 模式只看授权，模块没在 LSPosed 里启用时照样亮绿灯写「模块服务已连接」——
 * 可读剪贴板的是 system 进程里的 hook，模块没连上，一个字也不会被处理。
 */
class MonitorReadinessTest {

    @Test
    fun `授权与模块都齐了才算工作中`() {
        assertTrue(isMonitorActive(permissionGranted = true, moduleConnected = true))
    }

    @Test
    fun `只有授权但模块没连上不算工作中`() {
        assertFalse(isMonitorActive(permissionGranted = true, moduleConnected = false))
    }

    @Test
    fun `模块连着但没授权不算工作中`() {
        assertFalse(isMonitorActive(permissionGranted = false, moduleConnected = true))
    }

    @Test
    fun `两样都没给不算工作中`() {
        assertFalse(isMonitorActive(permissionGranted = false, moduleConnected = false))
    }

    @Test
    fun `未激活时副标题指出真正缺的那一项`() {
        assertEquals(
            R.string.status_module_disconnected,
            statusSubtitleRes(active = false, moduleConnected = false, batteryUnrestricted = true),
        )
        assertEquals(
            R.string.permission_missing,
            statusSubtitleRes(active = false, moduleConnected = true, batteryUnrestricted = true),
        )
    }

    @Test
    fun `工作中时先报电池没放开 再报模块已连接`() {
        assertEquals(
            R.string.status_battery_abnormal,
            statusSubtitleRes(active = true, moduleConnected = true, batteryUnrestricted = false),
        )
        assertEquals(
            R.string.status_module_connected,
            statusSubtitleRes(active = true, moduleConnected = true, batteryUnrestricted = true),
        )
    }

    @Test
    fun `没在工作中时电池不抢话`() {
        assertEquals(
            R.string.permission_missing,
            statusSubtitleRes(active = false, moduleConnected = true, batteryUnrestricted = false),
        )
    }
}
