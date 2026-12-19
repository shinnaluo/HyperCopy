package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 整页加载态只留一种写法。
 *
 * 以前六个页面各写一份进度圈：记录页是 `Box` + `padding(top)`、应用列表是 `align(Center)`、
 * 系统链接详情页还套了一层 `Column`，云端规则页则多一句话。进不同页面的「正在读」
 * 看起来都不一样。和空态（`EmptyPage`）一样，现在统一走 `LoadingPage`。
 *
 * 弹窗里的列表占位同样只有一种：`DialogLoadingPlaceholder()`（高度走
 * [io.github.hypercopy.ui.framework.DialogLoadingPlaceholderHeight]）。
 * 唯一还允许手写的是按钮里的小号进度圈（`CircularProgressIndicator(size = …)`），
 * 那个圈是按钮内容，不是「页面在加载」。
 */
class LoadingStateUnifiedTest {

    private fun pageFiles(): List<File> =
        File("src/main/java/io/github/hypercopy/ui/pages").walkTopDown()
            .filter { it.isFile && it.name.endsWith(".kt") }
            .toList()

    @Test
    fun `页面里不再手写整页进度圈`() {
        val offenders = pageFiles().filter { it.readText().contains("CircularProgressIndicator()") }
            .map { it.name }
        assertEquals("整页加载态请用 LoadingPage", emptyList<String>(), offenders)
    }

    @Test
    fun `原先六处都改走了统一组件`() {
        val expected = listOf(
            "src/main/java/io/github/hypercopy/ui/pages/history/JumpHistoryPage.kt",
            "src/main/java/io/github/hypercopy/ui/pages/app-list/AppListPage.kt",
            "src/main/java/io/github/hypercopy/ui/pages/rules/CloudRulesPage.kt",
            "src/main/java/io/github/hypercopy/ui/pages/rules/RuleEditorPage.kt",
            "src/main/java/io/github/hypercopy/ui/pages/rules/RulesPage.kt",
            "src/main/java/io/github/hypercopy/ui/pages/system-link-detail/SystemLinkAppDetailPage.kt",
        )
        expected.forEach { path ->
            val file = File(path)
            if (!file.exists()) return@forEach
            val text = file.readText()
            assertTrue("$path 应调用 LoadingPage", text.contains("LoadingPage"))
        }
    }

    @Test
    fun `选择器弹窗的加载占位走统一组件`() {
        val files = listOf(
            "src/main/java/io/github/hypercopy/ui/components/PackagePickerDialog.kt",
            "src/main/java/io/github/hypercopy/ui/components/AppActivityPickerDialog.kt",
        )
        files.forEach { path ->
            val text = File(path).readText()
            assertTrue("$path 应调用 DialogLoadingPlaceholder", text.contains("DialogLoadingPlaceholder()"))
            assertTrue("$path 不该再手写占位高度", !text.contains("height(200.dp)"))
            assertTrue("$path 不该再手写进度圈", !text.contains("CircularProgressIndicator"))
            assertTrue("$path 不该再自己写死 200.dp", !text.contains("200.dp"))
        }
    }

    @Test
    fun `选择器弹窗不拿列表为空当还没读完`() {
        val path = "src/main/java/io/github/hypercopy/ui/components/PackagePickerDialog.kt"
        val file = File(path)
        if (!file.exists()) return
        // 注释行不算：解释「为什么不拿 apps.isEmpty() 判加载」的那段本身会提到它
        val code = file.readLines().filterNot { it.trimStart().startsWith("//") }.joinToString("\n")
        // 真读到空列表时 apps.isEmpty() 一直为真，弹窗就永远转圈；两边统一用 loaded 记
        assertTrue("$path 应记 loaded 状态", code.contains("var loaded by remember"))
        assertTrue("$path 不该再用 apps.isEmpty() 判加载", !code.contains("apps.isEmpty()"))
        assertTrue("$path 占位条件应是 !loaded", code.contains("if (!loaded) {"))
    }
}
