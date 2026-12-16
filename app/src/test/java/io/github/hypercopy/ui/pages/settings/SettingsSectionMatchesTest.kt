package io.github.hypercopy.ui.pages.settings

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSectionMatchesTest {

    private val keywords = intArrayOf(1, 2, 3)
    private val lookup: (Int) -> String = { id ->
        when (id) {
            1 -> "短信验证码"
            2 -> "SMS Code"
            3 -> "自动填充延时"
            else -> ""
        }
    }

    @Test
    fun emptyQueryMatchesEverySection() {
        assertTrue(settingsSectionMatches(keywords, "", lookup))
        assertTrue(settingsSectionMatches(keywords, "   ", lookup))
    }

    @Test
    fun queryIsTrimmedAndCaseInsensitive() {
        assertTrue(settingsSectionMatches(keywords, "  sms  ", lookup))
        assertTrue(settingsSectionMatches(keywords, "延时", lookup))
    }

    @Test
    fun queryHittingNoKeywordHidesSection() {
        assertFalse(settingsSectionMatches(keywords, "导出", lookup))
    }

    @Test
    fun emptyKeywordListNeverMatchesNonEmptyQuery() {
        assertFalse(settingsSectionMatches(intArrayOf(), "短信", lookup))
        assertTrue(settingsSectionMatches(intArrayOf(), "", lookup))
    }
}
