package io.github.hypercopy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 复制直达那几个接线文件的「只写不读」守卫。
 *
 * 这几处钩子是全模块最难现场复现的一段：改错不会编译报错，只会在真机上表现为
 * 「复制之后气泡一动不动」。所以这里盯住两类没用的东西——读了键却从不使用的字段，
 * 以及叠在一起、前一段根本不生效的文档注释。
 */
class CopyDirectDeadCodeTest {

    private fun source(path: String): String {
        val file = File("src/main/java/io/github/hypercopy/hook/$path")
        return if (file.exists()) file.readText() else ""
    }

    private val cue = source("CopyDirectCue.java")
    private val hook = source("CopyDirectHook.java")

    @Test
    fun `cue 不该保留只写不读的键`() {
        // descriptionKey 曾经在 install 时反射取到、然后再也没有任何读方：
        // 既没写进气泡（副标题始终是系统原值），又让人以为「副标题已经改过」
        assertFalse("不该再反射取 COPY_TEXT_CUE_DESCRIPTION_KEY", cue.contains("DESC_KEY_FIELD"))
        assertFalse(cue.contains("descriptionKey"))
        // 四个真正写进 cue 的键必须还在
        listOf("packageKey", "nameKey", "titleKey", "iconKey").forEach {
            assertTrue("$it 丢了，气泡会缺一项", cue.contains("$it"))
        }
    }

    @Test
    fun `不该有两段叠在一起的方法注释`() {
        // 两段 `/** */` 紧挨着写，只有后一段生效，前一段在 IDE 里连悬停都看不到；
        // noteCalled 的「为什么和状态键分开存」就曾经被这样埋掉
        assertFalse(
            "相邻两段文档注释只有最后一段生效，前一段等于没写",
            Regex("""\*/\s*\n\s*/\*\*""").containsMatchIn(hook),
        )
    }

    @Test
    fun `记过标记只看真落盘的结果`() {
        // commit 失败却被当成「记过了」，诊断页就会永远停在「系统没调用过」
        assertTrue(hook.contains("if (!notedEntry && noteCalled(module, targetCode, requested))"))
        assertTrue(hook.contains("notedEntry = true;"))
    }
}
