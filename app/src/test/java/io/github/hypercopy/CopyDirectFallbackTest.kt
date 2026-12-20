package io.github.hypercopy

import io.github.hypercopy.hook.CopyDirectDriveTable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 内置网盘表：不依赖规则快照的那条底线。
 *
 * 这条底线存在的理由只有一个：规则快照是异步推过来的，空了就是空。以前一空就整条接管链
 * 直接放行，气泡退回「获取小米浏览器应用」，看上去和「hook 没挂上」一模一样。
 */
class CopyDirectFallbackTest {

    @Test
    fun `夸克链接认出夸克网盘`() {
        val target = CopyDirectDriveTable.lookup("https://pan.quark.cn/s/1a2b3c4d5e")
        assertEquals("com.quark.browser", target?.packageName)
        assertEquals("夸克网盘", target?.label)
    }

    @Test
    fun `微信里带前后缀的整段文本也能提取`() {
        val text = "分享一个文件给你 https://pan.quark.cn/s/abcdef123456 提取码 abcd"
        assertEquals("pan.quark.cn/s/abcdef123456", CopyDirectDriveTable.firstUrl(text)?.removePrefix("https://"))
        assertEquals("com.quark.browser", CopyDirectDriveTable.lookup(text)?.packageName)
    }

    @Test
    fun `其它网盘按域名认`() {
        assertEquals(
            "com.baidu.netdisk",
            CopyDirectDriveTable.lookup("https://pan.baidu.com/s/1xyz")?.packageName,
        )
        assertEquals(
            "com.xunlei.downloadprovider",
            CopyDirectDriveTable.lookup("https://pan.xunlei.com/s/VMxyz")?.packageName,
        )
        assertEquals(
            "com.mfcloudcalculate.networkdisk",
            CopyDirectDriveTable.lookup("https://www.123pan.com/s/abcd-efg")?.packageName,
        )
    }

    @Test
    fun `子域名与结尾标点不会误伤`() {
        assertEquals("com.quark.browser", CopyDirectDriveTable.lookup("https://pan.quark.cn/s/x。")?.packageName)
        assertEquals("com.baidu.netdisk", CopyDirectDriveTable.lookup("https://yun.baidu.com/s/1")?.packageName)
    }

    @Test
    fun `普通链接与纯文本一律不接管`() {
        assertNull(CopyDirectDriveTable.lookup("https://www.example.com/article/1"))
        assertNull(CopyDirectDriveTable.lookup("明天下午三点开会"))
        assertNull(CopyDirectDriveTable.lookup(""))
        assertNull(CopyDirectDriveTable.lookup(null))
    }

    @Test
    fun `两处接管都留了内置表兜底`() {
        val hook = File("src/main/java/io/github/hypercopy/hook/CopyDirectHook.java").readText()
        val cue = File("src/main/java/io/github/hypercopy/hook/CopyDirectCue.java").readText()
        val bridge = File("src/main/java/io/github/hypercopy/hook/CopyDirectBridge.kt").readText()
        // 两级判定已收进 bridge.decide()，两条路都必须走它，不许自己再抄一遍
        assertTrue("handler 路必须走共用判定", hook.contains("INSTANCE.decide(context, text,"))
        assertTrue("cue 路必须走共用判定", cue.contains("INSTANCE.decide(context, text,"))
        assertTrue(
            "共用判定里必须真的问内置表",
            bridge.contains("val builtIn = resolveBuiltIn(context, text, classLoader)"),
        )
        assertTrue(
            "共用判定里规则没命中不能提前返回，否则内置表永远轮不到",
            bridge.contains("if (fromRules != null) return fromRules"),
        )
        // 快照为空时不能再直接放行——那样内置表永远轮不到
        assertTrue(
            "handler 路不能因为快照为空就 return original",
            !hook.contains("没有规则快照（App 侧没同步过来）"),
        )
    }

    @Test
    fun `模式读不到时不再当作关闭`() {
        val hook = File("src/main/java/io/github/hypercopy/hook/CopyDirectHook.java").readText()
        assertTrue(
            "读不到 / 没设置过必须照做，否则 prefs 一读失败整条路静默失效",
            hook.contains("boolean direct = mode.isEmpty() || Config.JUMP_NOTIFICATION_MODE_MIUI_DIRECT.equals(mode);"),
        )
    }
}
