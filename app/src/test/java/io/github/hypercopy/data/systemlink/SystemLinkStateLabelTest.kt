package io.github.hypercopy.data.systemlink

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import io.github.hypercopy.R

/**
 * 系统链接详情页的域名状态：能认出来的翻中文。
 *
 * 这些 state 是 `pm get-app-links` 原样吐出来的小写英文，以前详情页直接把它当正文显示，
 * 中文界面上就冒出一个「verified」「none」。
 */
class SystemLinkStateLabelTest {

    @Test
    fun `认识的系统状态都翻成中文文案`() {
        assertEquals(R.string.system_link_state_verified, systemLinkStateLabelRes("verified"))
        assertEquals(R.string.system_link_state_selected, systemLinkStateLabelRes("selected"))
        assertEquals(R.string.system_link_state_selected, systemLinkStateLabelRes("enabled"))
        assertEquals(R.string.system_link_state_disabled, systemLinkStateLabelRes("disabled"))
        assertEquals(R.string.system_link_state_none, systemLinkStateLabelRes("none"))
        assertEquals(R.string.system_link_state_none, systemLinkStateLabelRes("unverified"))
    }

    @Test
    fun `大小写和空白不影响识别`() {
        assertEquals(R.string.system_link_state_verified, systemLinkStateLabelRes(" VERIFIED "))
        assertEquals(R.string.system_link_state_disabled, systemLinkStateLabelRes("Disabled"))
    }

    @Test
    fun `认不出来的状态返回空让界面显示原文`() {
        // 旧机型 dump 里是数字码，硬猜等于骗人：认不出来就别翻
        assertNull(systemLinkStateLabelRes("1024"))
        assertNull(systemLinkStateLabelRes(""))
        assertNull(systemLinkStateLabelRes("delegated"))
    }

    @Test
    fun `详情页不再把系统状态原文直接当正文`() {
        val source = listOf(
            File("src/main/java/io/github/hypercopy/ui/pages/system-link-detail/SystemLinkAppDetailPage.kt"),
        ).firstOrNull { it.exists() }?.readText() ?: return
        assertTrue("详情页要过 systemLinkStateLabelRes", source.contains("systemLinkStateLabelRes(domain.state)"))
        assertTrue("不能再有 text = domain.state", !source.contains("text = domain.state"))
    }

    @Test
    fun `开关把新值交给回调而不是取反当前状态`() {
        // 连点两下时「取反当前状态」两次都用同一份过期数据算，第二下把第一下又写回去
        val source = listOf(
            File("src/main/java/io/github/hypercopy/ui/pages/system-link-detail/SystemLinkAppDetailPage.kt"),
        ).firstOrNull { it.exists() }?.readText() ?: return
        assertTrue(!source.contains("onEnabledChange(!"))
        assertTrue(source.contains("onEnabledChange(it)"))
        assertTrue(source.contains("onEnabledChange(enabled)"))
    }
}
