package io.github.hypercopy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 页面上下留白的守卫。
 *
 * 底部那个 16dp 原本写在两处：页面参数默认值 `bottomContentPadding: Dp = 16.dp`，
 * 和二级页 Activity 里的 `calculateBottomPadding() + 16.dp`。同页两个 16 各自独立，
 * 改一处另一处不动；规则页还额外 `+ 12.dp`，于是同一个「最后一项离底边多远」
 * 在五个 Tab 里出现了两种结果。这里守住三件事：常量只有一份、两处调用都从常量取、
 * 页面不许在常量之上再叠一层。
 */
class PageInsetSourceTest {

    private val dimens = File("src/main/java/io/github/hypercopy/ui/framework/AppDimens.kt").readText()

    private val pages = listOf(
        "app-list/AppListPage.kt",
        "diagnostics/DiagnosticsPage.kt",
        "history/JumpHistoryPage.kt",
        "home/HomePage.kt",
        "jump/JumpChoicePage.kt",
        "mailcode/MailCodePage.kt",
        "rules/CloudRulesPage.kt",
        "rules/RulesPage.kt",
        "settings/SettingsPage.kt",
        "theme-settings/ThemeSettingsPage.kt",
    ).associateWith { File("src/main/java/io/github/hypercopy/ui/pages/$it").readText() }

    private val activities = listOf(
        "AppListActivity.kt",
        "JumpChoiceActivity.kt",
        "JumpHistoryActivity.kt",
        "MailCodeActivity.kt",
        "RuleDiagnosticsActivity.kt",
        "ThemeSettingsActivity.kt",
    ).associateWith { File("src/main/java/io/github/hypercopy/ui/activities/$it").readText() }

    @Test
    fun `底部留白只有一份定义`() {
        assertTrue(dimens.contains("val PageBottomInset = 16.dp"))
        // AppDimens 里 16dp 只应有两处有名有姓的常量：SpacingLg 和 PageBottomInset，
        // 多出来的就是有人又插了一个裸值
        assertEquals(2, Regex("""val \w+ = 16\.dp""").findAll(dimens).count())
    }

    @Test
    fun `页面参数默认值走常量`() {
        pages.forEach { (name, text) ->
            assertTrue("$name 不应再裸写 16.dp", !text.contains("bottomContentPadding: Dp = 16.dp"))
            assertTrue("$name 应使用 PageBottomInset", text.contains("bottomContentPadding: Dp = PageBottomInset"))
        }
    }

    @Test
    fun `二级页 Activity 的底部安全区也从常量取`() {
        activities.forEach { (name, text) ->
            assertTrue("$name 不应再裸写 + 16.dp", !text.contains("calculateBottomPadding() + 16.dp"))
            assertTrue("$name 应使用 PageBottomInset", text.contains("calculateBottomPadding() + PageBottomInset"))
        }
    }

    @Test
    fun `任何页面都不在底部留白之上再叠一层`() {
        // 规则页曾经是 `bottomContentPadding + 12.dp`，比其它 Tab 多出一截，
        // 同一个「最后一项离底边多远」在五个 Tab 里出现两种结果
        pages.forEach { (name, text) ->
            assertTrue(
                "$name 不应在 bottomContentPadding 之上再加数",
                !Regex("""bottomContentPadding\s*\+\s*[0-9]+\.dp""").containsMatchIn(text),
            )
        }
    }
}
