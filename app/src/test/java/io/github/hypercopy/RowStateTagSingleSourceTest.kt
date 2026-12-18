package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 行内状态标签只许有一份实现，尺寸也不许再写裸值。
 *
 * 它原来是 `RuleRows.kt` 里的私有 `RuleStateTag`：11sp、6dp 圆角、6/1dp 内边距全是字面量，
 * 而全 App 其它字号都走 `AppDimens`。两套规则行（详情卡 / 分组视图）都挂这枚标签，
 * 样式散在组件里改一处就要翻两处。
 */
class RowStateTagSingleSourceTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    @Test
    fun `规则行只调用通用标签`() {
        val rows = read("src/main/java/io/github/hypercopy/ui/components/RuleRows.kt")
        if (rows.isEmpty()) return
        assertFalse("旧的私有实现应该已经删掉", rows.contains("RuleStateTag"))
        assertEquals(3, occurrences(rows, "RowStateTag("))
    }

    @Test
    fun `尺寸只有一处定义`() {
        val dimens = read("src/main/java/io/github/hypercopy/ui/framework/AppDimens.kt")
        val tag = read("src/main/java/io/github/hypercopy/ui/components/RowStateTag.kt")
        if (dimens.isEmpty() || tag.isEmpty()) return
        listOf("StateTagFontSize", "StateTagCornerRadius", "StateTagPaddingHorizontal", "StateTagPaddingVertical")
            .forEach { assertTrue("AppDimens 缺 $it", dimens.contains("val $it =")) }
        assertFalse("组件里不该再写字号字面量", tag.contains("11.sp"))
        assertFalse("组件里不该再写圆角字面量", tag.contains("6.dp"))
    }

    @Test
    fun `记录行注释与常量一致`() {
        val page = read("src/main/java/io/github/hypercopy/ui/pages/history/JumpHistoryPage.kt")
        if (page.isEmpty()) return
        assertFalse("注释里还写着「最多两行」", page.contains("最多两行"))
        assertTrue(page.contains("HISTORY_LINE_LIMIT = 3"))
    }

    private fun occurrences(haystack: String, needle: String): Int {
        var count = 0
        var index = haystack.indexOf(needle)
        while (index >= 0) {
            count++
            index = haystack.indexOf(needle, index + needle.length)
        }
        return count
    }
}
