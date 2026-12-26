package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 两类「看着还在、其实永远不会跑」的代码，别再长回来。
 *
 * 一是纯转发的包装函数：`jumpNotificationModeFromValue` 只是把
 * `JumpNotificationMode.from` 包了一层，实际调用方都直接用 from，留着只会让人以为
 * 这里还有什么额外处理。
 *
 * 二是 `WebViewClient.shouldOverrideUrlLoading(WebView, String)`：API 24 起框架只回调
 * WebResourceRequest 那个重载，本模块 minSdk 33，字符串版永远等不到调用。
 */
class DeadCodeGuardTest {

    private fun source(path: String): String? = File(path).takeIf { it.exists() }?.readText()

    @Test
    fun `跳转通知模式不再有转发包装`() {
        val text = source("src/main/java/io/github/hypercopy/ui/framework/UiStrings.kt") ?: return
        assertFalse(
            "取模式统一用 JumpNotificationMode.from",
            text.contains("jumpNotificationModeFromValue"),
        )
    }

    @Test
    fun `规则库里不再留没人读的云取包名常量`() {
        val text = source("src/main/java/io/github/hypercopy/data/rules/RuleRepository.kt") ?: return
        assertFalse(
            "云取包名只有 RuleGroup 内部排序要用，RuleRepository 里那份从来没人读",
            text.contains("YUNGET_PACKAGE"),
        )
    }

    @Test
    fun `备份流程不再收一个没用过的设置仓库`() {
        val text = source("src/main/java/io/github/hypercopy/ui/pages/settings/SettingsBackupFlow.kt") ?: return
        assertFalse(
            "SettingsBackupFlow 全程没读写设置，留着这个参数只是让调用方多 new 一个实例",
            text.contains("SettingsRepository"),
        )
    }

    @Test
    fun `通知可发判定只有一个名字`() {
        val text = source("src/main/java/io/github/hypercopy/clipboard/jump/PendingJumpCoordinator.kt") ?: return
        assertFalse(
            "shouldPostJumpNotification 和 notify 包的 canDeliverNotification 参数、语义完全一样，"
                + "两个名字会让以后的判定改动只落到其中一处，而且它的单测和 NotificationDeliveryTest 重了",
            text.contains("shouldPostJumpNotification"),
        )
    }

    @Test
    fun `验证码错过计数不再留只看总数的派生属性`() {
        val text = source("src/main/java/io/github/hypercopy/data/events/EventLogRepository.kt") ?: return
        assertFalse(
            "CodeMissSummary.hasMiss 只是 total > 0，首页判断直接写 total，全仓只有它自己的单测在调用",
            text.contains("val hasMiss"),
        )
    }

    @Test
    fun `补查入口不再收一个没人传的死参数`() {
        val text = source("src/main/java/io/github/hypercopy/mail/MailCodePoller.kt") ?: return
        assertFalse(
            "requestPoll 的 manual 形参从来没有调用方传 true：界面上点「立即检查」走的是 pollNow，"
                + "留着它只会让人以为还有一条「手动跳过冷却」的路",
            text.contains("manual: Boolean"),
        )
        assertFalse(
            "顺带补查不该还留着 manual 分支",
            text.contains("if (!manual)"),
        )
    }

    @Test
    fun `分组行不再收一个只给缩进用的层级参数`() {
        val text = source("src/main/java/io/github/hypercopy/ui/pages/rules/RulePageParts.kt") ?: return
        val start = text.indexOf("internal fun GroupCellRow(")
        if (start < 0) return
        val end = text.indexOf("/** 规则快筛的四档", start)
        val signature = text.substring(start, if (end > 0) end else text.length)
        assertFalse(
            "GroupCellRow 的 tier 形参只在按层级缩进时用过，缩进取消（tierIndent 一律 0）之后函数体里一次都没读它，"
                + "传进来只是让调用方多算一遍；要恢复缩进就重新加参数，别留个摆设",
            signature.contains("tier: Int"),
        )
    }

    @Test
    fun `WebViewClient 不再覆盖过时的字符串重载`() {
        listOf(
            "src/main/java/io/github/hypercopy/clipboard/jump/HeadlessWebViewResolver.kt",
            "src/main/java/io/github/hypercopy/ui/pages/rules/RuleBrowserPage.kt",
        ).forEach { path ->
            val text = source(path) ?: return@forEach
            assertFalse(
                "$path 里的 shouldOverrideUrlLoading(view, url: String) 永远不会被回调",
                text.contains("shouldOverrideUrlLoading(view: WebView, url: String)")
                    || text.contains("shouldOverrideUrlLoading(view: WebView, url: String): Boolean"),
            )
        }
    }

    @Test
    fun `三个没人读的形参别再回来`() {
        // 形状一样：调用方认真填了一个值，函数体里一次都没读。编译器不会因为形参没被读报警，
        // 于是它们就这么留下来了，还让人以为「传进去会影响行为」。
        val resolver = source("src/main/java/io/github/hypercopy/clipboard/jump/HeadlessWebViewResolver.kt")
        if (resolver != null) {
            assertFalse(
                "Preload 自己就持有 context（解析和启动都用它），continueLaunch 那个同名形参在函数体里没被读过",
                resolver.contains("fun continueLaunch(context: Context"),
            )
        }
        val bars = source("src/main/java/io/github/hypercopy/ui/pages/rules/RulesPageTopBars.kt")
        if (bars != null) {
            assertFalse(
                "排序/批量浮动条和分类胶囊都不看规则列表，rules 只在形参里出现过",
                bars.contains("rules: List<RuleConfig>"),
            )
        }
        val screen = source("src/main/java/io/github/hypercopy/ui/framework/AppScreen.kt")
        if (screen != null) {
            assertFalse(
                "主题是独立页面（ThemeSettingsActivity）改的，AppScreen 从来没调过这个回调",
                screen.contains("onColorModeChange"),
            )
        }
    }

    @Test
    fun `按分组整组换包名那条死路别再回来`() {
        val dialogs = source("src/main/java/io/github/hypercopy/ui/pages/rules/RuleListDialogs.kt")
        if (dialogs != null) {
            // 这个字段只有两个写入点，且都写 null：没有任何入口能把它设成某个分组。
            // 它带出来的「按分组整组换包名」分支因此永远走不到，v1.291 一并删了。
            assertFalse("pickingGroupId 从来没人设成非空，留着只会让人以为还有这条路", dialogs.contains("var pickingGroupId"))
            assertFalse("别再读这个永远为 null 的状态", dialogs.contains("state.pickingGroupId"))
        }
        val repo = source("src/main/java/io/github/hypercopy/data/rules/RuleRepository.kt")
        if (repo != null) {
            assertFalse(
                "replacePackageByGroup 的唯一调用方就是那条死分支，跟着一起删了",
                repo.contains("fun replacePackageByGroup("),
            )
        }
    }

    @Test
    fun `应用选择器不再算一个没人读的 isSystem`() {
        val text = source("src/main/java/io/github/hypercopy/ui/components/PackagePickerDialog.kt") ?: return
        assertFalse(
            "PickableApp.isSystem 构造时查了一次 FLAG_SYSTEM，但全仓没有任何地方读它：列表只按 label 排序，"
                + "也没有「系统应用」标记。要标记就真的用起来，别在读一遍应用列表时白算一遍",
            text.contains("isSystem"),
        )
        assertFalse(
            "字段删掉后 ApplicationInfo 这个 import 也随之无用",
            text.contains("import android.content.pm.ApplicationInfo"),
        )
    }

    @Test
    fun `备份里恢复的名册与短信包要在回执里说出来`() {
        // ImportResult.ignoredRestored / smsPacksRestored 这两个数原来只被赋值、没人读：
        // 确认框承诺「删过的云规则名册、短信关键词包会一并恢复」，恢复完却一个字不提。
        // 现在接进了回执，防止以后又被改回「算了但不说」。
        val flow = source("src/main/java/io/github/hypercopy/ui/pages/settings/SettingsBackupFlow.kt") ?: return
        assertTrue(
            "回执要读 ignoredRestored / smsPacksRestored，否则这两个字段等于死数据",
            flow.contains("result.ignoredRestored") && flow.contains("result.smsPacksRestored"),
        )
        listOf("values", "values-en").forEach { dir ->
            val xml = source("src/main/res/$dir/strings.xml") ?: return@forEach
            assertTrue(
                "$dir 缺 settings_backup_import_roster_restored，回执里会显示成裸键名",
                xml.contains("name=\"settings_backup_import_roster_restored\""),
            )
        }
    }

    @Test
    fun `设置页不再挂一个没人读的项目地址常量`() {
        // 关于页用的是 HomePage 自己那份 HOME_PAGE_URL；SettingsOptions 里这份从来没人读，
        // 两处各写一遍同一个地址，改仓库名只会改到一处
        val text = source("src/main/java/io/github/hypercopy/ui/pages/settings/SettingsOptions.kt") ?: return
        assertFalse(
            "ABOUT_PROJECT_URL 全仓零引用，留着只会让人以为设置页还有「关于」入口在用它",
            text.contains("ABOUT_PROJECT_URL"),
        )
    }
}
