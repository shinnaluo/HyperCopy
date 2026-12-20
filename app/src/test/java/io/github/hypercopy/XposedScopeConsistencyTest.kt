package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 作用域只能声明成一份语义。
 *
 * 模块 hook 的是 `com.android.server.clipboard.ClipboardService`，跑在 system_server 里。
 * 新式管理器读 `META-INF/xposed/scope.list`（写着 system），老式路径读 meta-data 指向的
 * `@array/xposed_scope`——那一份以前写的是 android，等于告诉管理器「去 hook 一个叫
 * android 的 App」，两边对不上，模块在半老的装上就不生效。
 */
class XposedScopeConsistencyTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private fun arrayScope(): Set<String> {
        val xml = read("src/main/res/values/arrays.xml")
        if (xml.isEmpty()) return emptySet()
        val block = xml.substringAfter("<string-array name=\"xposed_scope\">", "")
            .substringBefore("</string-array>")
        return Regex("<item>([^<]+)</item>").findAll(block).map { it.groupValues[1].trim() }.toSet()
    }

    private fun fileScope(): Set<String> {
        val text = read("src/main/resources/META-INF/xposed/scope.list")
        return text.lines().map { it.trim() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toSet()
    }

    @Test
    fun `两处作用域声明一致`() {
        val legacy = arrayScope()
        if (legacy.isEmpty()) return
        assertEquals(fileScope(), legacy)
    }

    @Test
    fun `作用域里没有再写 android`() {
        val legacy = arrayScope()
        if (legacy.isEmpty()) return
        assertTrue("android 是「一个叫 android 的 App」，勾了它等于什么都没勾", "android" !in legacy)
    }

    @Test
    fun `剪贴板 hook 的宿主与复制直达的宿主都在作用域里`() {
        val legacy = arrayScope()
        if (legacy.isEmpty()) return
        // 一个本进程（ClipboardService 跑在 system_server），一个跨进程（系统气泡在澎湃AI引擎里）
        assertTrue("system_server", "system" in legacy)
        assertTrue("复制直达", "com.xiaomi.aicr" in legacy)
    }
}
