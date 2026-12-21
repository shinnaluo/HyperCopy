package io.github.hypercopy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 「复制」这个动作的图标守卫。
 *
 * 全 App 复制都画 `MiuixIcons.Copy`（首页码卡、设置项、邮件码卡），只有规则编辑页右上角
 * 那个按钮画的是 `MiuixIcons.Forward`——而它做的事就是 `AppClipboard.copyVerified` 把规则
 * JSON 塞进剪贴板。同一个动作两种图标，用户看见箭头会以为是「转发 / 下一步」。
 * 这一条钉住：复制就用 Copy，编辑页不许再出现 Forward。
 */
class CopyIconConsistencyTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private fun stripComments(text: String): String = text
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("//[^\\n]*"), "")

    @Test
    fun `规则编辑页的复制按钮用 Copy 图标`() {
        val source = stripComments(read("src/main/java/io/github/hypercopy/ui/pages/rules/RuleEditorPage.kt"))
        assertTrue(
            "导出规则=复制 JSON 到剪贴板，图标要跟全 App 的复制一致",
            source.contains(
                "Icon(imageVector = MiuixIcons.Copy, " +
                    "contentDescription = stringResource(R.string.action_export_rule))",
            ),
        )
        assertTrue(
            "Forward 是按「转发 / 下一步」理解的箭头，别再用在复制上",
            !source.contains("MiuixIcons.Forward"),
        )
    }

    @Test
    fun `全 ui 目录里复制按钮都用同一个图标`() {
        val dir = File("src/main/java/io/github/hypercopy/ui")
        val offenders = dir.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(dir).path to stripComments(it.readText()) }
            // 一行里同时出现 Copy 语义的文案键和 Forward 图标，才算「用箭头做复制」
            .filter { (_, text) -> text.contains("MiuixIcons.Forward") && text.contains("action_export_rule") }
            .map { it.first }
            .toList()
        assertEquals("这些文件用箭头图标做复制：$offenders", emptyList<String>(), offenders)
    }
}
