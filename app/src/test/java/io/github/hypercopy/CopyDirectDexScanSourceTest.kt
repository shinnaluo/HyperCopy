package io.github.hypercopy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 「扫 dex 找混淆类」这套办法只许有一份。
 *
 * 它原来在 [CopyDirectHook] 和 [CopyDirectCue] 里各抄了一段几乎逐字的实现：拿
 * `pathList.dexElements`、逐个 `dexFile.entries()`、限时三秒、筛短名。两份只要有一份被改动
 * （比如把预算从 3 秒调大、或者把 `Class.forName` 的 loader 换掉），另一份就会悄悄留在旧行为上，
 * 而这种差异在真机上只会表现为「某一版某个 hook 找不到类」，没有任何报错指向这里。
 */
class CopyDirectDexScanSourceTest {

    private fun hook(name: String): String {
        val file = File("src/main/java/io/github/hypercopy/hook/$name")
        return if (file.exists()) file.readText() else ""
    }

    private val scan = hook("CopyDirectDexScan.java")
    private val directHook = hook("CopyDirectHook.java")
    private val cue = hook("CopyDirectCue.java")

    /** 只看代码：注释里提到 `dexElements` 是在讲「以前抄过一份」，不算实现。 */
    private fun code(source: String): String =
        source.replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
            .replace(Regex("""//[^\n]*"""), "")

    @Test
    fun `两个 hook 都不许自己再实现一遍扫 dex`() {
        for ((name, raw) in listOf("CopyDirectHook" to directHook, "CopyDirectCue" to cue)) {
            assertTrue("$name 读不到", raw.isNotEmpty())
            val source = code(raw)
            assertFalse("$name 不该再碰 dexElements", source.contains("dexElements"))
            assertFalse("$name 不该再自己反射 pathList", source.contains("\"pathList\""))
            assertFalse("$name 不该再自带扫类预算常量", source.contains("SCAN_BUDGET_MILLIS"))
            assertFalse("$name 不该再自带短名阈值", source.contains("MAX_SCAN_NAME_LENGTH"))
        }
    }

    @Test
    fun `两个 hook 都走同一份实现`() {
        val calls = Regex("""CopyDirectDexScan\.find\(""").findAll(directHook + cue).count()
        assertEquals("两处 hook 各调用一次 CopyDirectDexScan.find", 2, calls)
        assertEquals("扫类预算只该在 CopyDirectDexScan 里定义一次",
            1, Regex("""SCAN_BUDGET_MILLIS = """).findAll(scan).count())
        assertTrue(scan.contains("long SCAN_BUDGET_MILLIS = 3000L"))
    }
}
