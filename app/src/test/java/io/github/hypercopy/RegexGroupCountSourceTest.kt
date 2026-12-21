package io.github.hypercopy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 「一条正则有几个捕获组」只能有一份实现。
 *
 * 原来有两份一模一样的 `runCatching { Regex(pattern).toPattern().matcher("").groupCount() }`：
 * `TemplatePlaceholders` 里私有一份（返回 `Int?`，正则写不通就跳过体检），
 * `RuleEditorHelpers` 里 `internal` 一份（返回 `Int`，写不通当 0）。两者算的是同一件事，
 * 差别只在正则编译失败时的返回，改一处忘另一处就是两边结论打架。这里钉住「只有一处」。
 */
class RegexGroupCountSourceTest {

    private val root = File("src/main/java/io/github/hypercopy")

    private fun sources(): List<Pair<String, String>> =
        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(root).path to stripComments(it.readText()) }
            .toList()

    private fun stripComments(text: String): String = text
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("//[^\\n]*"), "")

    @Test
    fun `数捕获组的实现只有一处`() {
        val expr = ".toPattern().matcher(\"\")"
        val owners = sources()
            .filter { (_, text) -> text.contains(expr) }
            .map { it.first }
        assertEquals("这段实现被复制成了多份：$owners", listOf("data/rules/RegexGroupCount.kt"), owners)
    }

    @Test
    fun `两处调用都走共用的那一份`() {
        val byPath = sources().toMap()
        assertTrue(
            "编辑器那边要保留写不通当 0 的语义",
            byPath.getValue("ui/pages/rules/RuleEditorHelpers.kt")
                .contains("internal fun captureGroupCount(pattern: String): Int = captureGroupCountOrNull(pattern) ?: 0"),
        )
        assertTrue(
            "模板体检那边要保留写不通就跳过（null）的语义",
            byPath.getValue("data/rules/TemplatePlaceholders.kt")
                .contains("extractionRegexes.map(::captureGroupCountOrNull)"),
        )
    }
}
