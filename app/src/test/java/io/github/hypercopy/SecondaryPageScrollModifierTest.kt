package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 二级页的 `SecondaryPageScaffold` 会给内容一个 `Modifier`（`nestedScroll` 连接），
 * 让页头的大标题跟着内容一起收起。
 *
 * 这个 modifier 不看类型是看不出来的——漏掉它页面照样能滚，只是大标题永远摊在那儿、
 * 滚动也不再交给页头接管。规则编辑页和主题页就是漏掉的两处，所以这里按调用点钉住：
 * 内容 lambda 的第二个参数必须收下来，而且不能直接丢掉。
 */
class SecondaryPageScrollModifierTest {

    private val sourceRoot: File by lazy { File("src/main/java") }

    private fun kotlinSources(): List<File> {
        val root = sourceRoot
        if (!root.isDirectory) return emptyList()
        return root.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    @Test
    fun `每个二级页都要把 scaffold 给的滚动 modifier 用起来`() {
        val files = kotlinSources()
        if (files.isEmpty()) return
        val offenders = mutableListOf<String>()
        files.forEach { file ->
            val text = file.readText()
            if (!text.contains("SecondaryPageScaffold(")) return@forEach
            // 只有定义处（framework 里那个文件）没有内容 lambda 的第二参
            if (!text.contains("paddingValues,")) return@forEach
            val dropped = Regex("""\{\s*paddingValues\s*,\s*_\s*->""").containsMatchIn(text)
            if (dropped || !text.contains("scrollModifier")) {
                offenders += file.path
            }
        }
        assertTrue(
            "这些页把 nestedScroll modifier 丢了，页头大标题不会跟着收：$offenders",
            offenders.isEmpty(),
        )
    }

    @Test
    fun `nestedScroll 要挂在滚动容器外侧`() {
        val editor = File("src/main/java/io/github/hypercopy/ui/pages/rules/RuleEditorPage.kt")
        if (!editor.exists()) return
        val text = editor.readText().replace("\r\n", "\n")
        val then = text.indexOf(".then(scrollModifier)")
        val scroll = text.indexOf(".verticalScroll(")
        assertTrue("规则编辑页要把 scaffold 的 modifier 接到滚动容器上", then >= 0)
        assertTrue("modifier 必须写在 verticalScroll 之前，否则收不到滚动事件", then < scroll)
    }
}
