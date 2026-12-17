package io.github.hypercopy.ui.pages.rules

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EditorRegexValidationTest {
    @Test
    fun `写得通的规则一次过`() {
        assertNull(
            firstInvalidRegex(
                triggerRegexes = listOf("https?://example\\.com/(\\d+)", ""),
                extractionRegexes = listOf("code=(\\d{6})"),
            ),
        )
    }

    @Test
    fun `空串不算错_调用方会用兜底正则`() {
        assertNull(firstInvalidRegex(triggerRegexes = listOf("", "  "), extractionRegexes = listOf("")))
    }

    @Test
    fun `匹配正则坏了要说清是第几条`() {
        assertEquals(
            EditorRegexProblem.Trigger(2),
            firstInvalidRegex(
                triggerRegexes = listOf("https://a\\.com", "https://b\\.com/(\\d+"),
                extractionRegexes = emptyList(),
            ),
        )
    }

    @Test
    fun `取码正则坏了要说清是第几条`() {
        assertEquals(
            EditorRegexProblem.Extraction(3),
            firstInvalidRegex(
                triggerRegexes = listOf(".*"),
                extractionRegexes = listOf("(a)", "(b)", "(?<code>\\d{6}"),
            ),
        )
    }

    @Test
    fun `匹配正则先于取码正则报告`() {
        assertEquals(
            EditorRegexProblem.Trigger(1),
            firstInvalidRegex(triggerRegexes = listOf("[abc"), extractionRegexes = listOf("(x")),
        )
    }

    @Test
    fun `命名组与贪婪通配都是合法写法`() {
        assertEquals(true, isValidRegex("(?<code>\\d{6})"))
        assertEquals(true, isValidRegex(".*"))
        assertEquals(false, isValidRegex("*"))
    }
}
