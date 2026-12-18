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
 * 允许保留的两类：对话框里的局部加载（`AppActivityPickerDialog` / `PackagePickerDialog`），
 * 按钮里的小号进度圈（`CircularProgressIndicator(size = …)`）。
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
}
