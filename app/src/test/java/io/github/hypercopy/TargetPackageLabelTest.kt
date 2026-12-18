package io.github.hypercopy

import io.github.hypercopy.data.rules.RuleCategory
import io.github.hypercopy.ui.pages.rules.CategoryOpenMode
import io.github.hypercopy.ui.pages.rules.targetPackageLabelRes
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 编辑页「目标包名」那一格的必填提示只有一处判断。
 *
 * 原来这一格在链接类分支和非链接类分支里各写了一遍，唯一差别是 `labelRes` 用「必填」还是
 * 「选填」，而「非链接 + 直接开 App」里那层 if/else 又把同一格抄了第二次。
 */
class TargetPackageLabelTest {

    @Test
    fun `直接打开某个 App 才是必填`() {
        assertEquals(
            R.string.editor_label_package_name_required,
            targetPackageLabelRes(RuleCategory.Text, CategoryOpenMode.DirectApp),
        )
        assertEquals(
            R.string.editor_label_package_name_required,
            targetPackageLabelRes(RuleCategory.Express, CategoryOpenMode.DirectApp),
        )
    }

    @Test
    fun `链接类与非直接打开都是选填`() {
        assertEquals(
            R.string.editor_label_package_name_optional,
            targetPackageLabelRes(RuleCategory.Link, CategoryOpenMode.DirectApp),
        )
        assertEquals(
            R.string.editor_label_package_name_optional,
            targetPackageLabelRes(RuleCategory.Text, CategoryOpenMode.Url),
        )
    }
}
