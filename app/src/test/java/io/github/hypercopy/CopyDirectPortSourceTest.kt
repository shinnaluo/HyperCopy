package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「照 HyperEnhance 三处 hook 完整移植」这件事的结构守卫。
 *
 * 反编译那边的结论是硬事实：系统写图标写的是自家 drawable **资源名**，气泡自己画的时候
 * 用的是 `BubbleView.a(CueData)`。这里把三处钩子和图标口径钉在源码上，免得以后顺手
 * 改回「自己拼 content://」或者漏掉第三处，又变成复制之后只弹系统兜底气泡。
 */
class CopyDirectPortSourceTest {

    private fun source(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private val hookDir = "src/main/java/io/github/hypercopy/hook"

    private val hook = source("$hookDir/CopyDirectHook.java")
    private val cue = source("$hookDir/CopyDirectCue.java")
    private val bubble = source("$hookDir/CopyDirectBubble.java")
    private val icons = source("$hookDir/CopyDirectIcons.kt")
    private val bridge = source("$hookDir/CopyDirectBridge.kt")
    private val entry = source("$hookDir/HookEntry.java")

    @Test
    fun `气泡图标写的是资源名不是自造的 uri`() {
        // 系统的 copy_text_jump_app_icon_res 里放的是 app_icon_xxx / notification_icon_website
        // 这类资源名；塞 content:// 进去它取不到图，整条 cue 就可能不显示
        assertTrue(cue.contains("write(cue, iconKey,"))
        assertTrue(cue.contains("usableResName(context, decision.getIconRes())"))
        assertFalse(cue.contains("write(cue, iconKey, decision.getIconUri())"))
        assertTrue(bridge.contains("val iconRes: String"))
    }

    @Test
    fun `资源名向系统自己要`() {
        // w40.a(pkg) 才是系统认可的图标名；自己按包名拼名字容易拼出查不到的资源
        assertTrue(icons.contains("\"w40\""))
        assertTrue(icons.contains("notification_icon_website"))
        assertTrue(bridge.contains("CopyDirectIcons.resName(classLoader, packageName)"))
    }

    @Test
    fun `handler 那条路的图标走系统的 g`() {
        // pm4.g(Context, int) 会把 drawable 画进 aicr 自己的 FileProvider 并给它能读的 URI，
        // 自拼的 URI 在子进程里常常读不到，气泡就只剩文字没有图
        assertTrue(hook.contains("getDeclaredMethod(\"g\", Context.class, int.class)"))
        assertTrue(hook.contains("CopyDirectIcons.INSTANCE.resId"))
        assertTrue(hook.contains("iconOf.invoke(null, context, resId)"))
    }

    @Test
    fun `第三处钩子是气泡自身`() {
        assertTrue(bubble.contains("com.xiaomi.ai.bubble.core.bubbleview.view.BubbleView"))
        assertTrue(bubble.contains("com.xiaomi.ai.bubble.core.model.CueData"))
        assertTrue(bubble.contains("getApplicationIcon(packageName)"))
        // 决策进程与气泡进程常常不是同一个，只留内存会读不到
        assertTrue(bubble.contains("externalCacheDir"))
        assertTrue(entry.contains("CopyDirectBubble.install(this, classLoader)"))
    }

    @Test
    fun `三处钩子各有独立开关，坏一处不连坐`() {
        // 厂商换个类名就只该那一处失效，另外两处照旧工作
        assertTrue(entry.contains("if (!CopyDirectCue.isInstalled())"))
        assertTrue(entry.contains("if (!CopyDirectBubble.isInstalled())"))
        assertTrue(bubble.contains("static boolean isInstalled()"))
    }
}
