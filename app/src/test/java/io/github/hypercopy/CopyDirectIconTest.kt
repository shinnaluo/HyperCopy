package io.github.hypercopy

import io.github.hypercopy.hook.CopyDirectIcons
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 图标这条线：气泡数据里 `iconUri` 是必填项，给空就等于整条数据作废。
 *
 * 对照 HyperEnhance（它稳就稳在这一步）：它每次都给 `pm4.g(context, 一个真实存在的
 * drawable id)`，永远是 `content://media/external/...` 这种系统自己认的 URI。
 * 我们之前两条兜底都断了：
 * 1. 图标名是照「app_icon_ + 包名」猜的，夸克这类系统不认识的包根本没有这张图；
 * 2. 兜底写 PNG 那条路用 `Class.forName` 找 aicr 的 FileProvider，但没带类加载器，
 *    找的是模块自己的加载器，必然 ClassNotFoundException，于是又回到 null。
 */
class CopyDirectIconTest {

    private val bridge = File("src/main/java/io/github/hypercopy/hook/CopyDirectBridge.kt").readText()
    private val icons = File("src/main/java/io/github/hypercopy/hook/CopyDirectIcons.kt").readText()
    private val cue = File("src/main/java/io/github/hypercopy/hook/CopyDirectCue.java").readText()
    private val hook = File("src/main/java/io/github/hypercopy/hook/CopyDirectHook.java").readText()

    @Test
    fun `兜底图标用的是系统真有的那张网页图`() {
        assertEquals("notification_icon_website", CopyDirectIcons.WEB_FALLBACK)
    }

    @Test
    fun `写图标时必须带 aicr 的类加载器`() {
        assertTrue(
            "Class.forName 不带 loader 找的是模块自己的加载器，aicr 的类永远找不到",
            bridge.contains("Class.forName(HCE_PROVIDER_CLASS, true, classLoader)"),
        )
        assertTrue(
            "writeIcon 必须把 loader 透传下去",
            bridge.contains("private fun writeIcon(context: Context, packageName: String, classLoader: ClassLoader? = null)"),
        )
    }

    @Test
    fun `内置表命中的图标名问 w40 而不是自己拼`() {
        assertTrue(
            "有 loader 时必须走 CopyDirectIcons.resName（即 aicr 的 w40.a）",
            bridge.contains("CopyDirectIcons.resName(classLoader, target.packageName)"),
        )
    }

    @Test
    fun `图标名必须先落地校验再交给系统`() {
        assertTrue(
            "cue 路也必须过 usableResName，否则写进气泡的是一个不存在的 drawable 名",
            cue.contains("usableResName(context, decision.getIconRes())"),
        )
        assertTrue(icons.contains("fun usableResName(context: Context?, resName: String?): String"))
    }

    @Test
    fun `拿不到专属图标就退网页图，绝不给空`() {
        assertTrue(hook.contains("usableResName(context, decision.getIconRes())"))
        assertTrue(
            "iconUri 为空时宁可放行，也不能把 null 塞进 copyDirectData",
            hook.contains("图标 URI 为空，这次不接管"),
        )
    }
}
