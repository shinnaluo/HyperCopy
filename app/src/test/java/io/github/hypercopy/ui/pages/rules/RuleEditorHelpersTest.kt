package io.github.hypercopy.ui.pages.rules

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 提交到规则仓库时用的文件名清洗。
 *
 * 规则名是用户自己起的，里面冒出 `/`、`:`、`?` 这类字符是常事；拼进 GitHub 的
 * `?filename=` 之前必须清干净，否则链接要么打不开，要么在别人的仓库里落成一个怪文件。
 */
class RuleEditorHelpersTest {

    @Test
    fun illegalPathCharsBecomeUnderscore() {
        assertEquals("115_分享链接", "115/分享链接".toRuleFileNamePart())
        // 空格不在清洗范围里：文件名里带空格是合法的，别顺手改成下划线
        assertEquals("a_b_c_d_e_f_g_h_i j", "a\\b:c*d?e\"f<g>h|i j".toRuleFileNamePart())
    }

    @Test
    fun surroundingSpacesAreTrimmed() {
        assertEquals("115分享链接", "  115分享链接  ".toRuleFileNamePart())
    }

    @Test
    fun chineseAndDigitsAreKeptAsIs() {
        assertEquals("百度网盘-云取2", "百度网盘-云取2".toRuleFileNamePart())
    }

    @Test
    fun blankInputStaysBlankSoCallerCanFallBack() {
        assertEquals("", "   ".toRuleFileNamePart())
    }

    @Test
    fun firstNonBlankOrPicksFirstUsableValue() {
        assertEquals("b", listOf("", "  ", "b", "c").firstNonBlankOr("d"))
        assertEquals("d", emptyList<String>().firstNonBlankOr("d"))
    }
}