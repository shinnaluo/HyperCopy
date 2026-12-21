package io.github.hypercopy.ui.pages.rules

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.data.rules.RuleActionMode
import io.github.hypercopy.data.rules.RuleCategory
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.captureGroupCountOrNull
import io.github.hypercopy.data.rules.toJson
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.SpacingSm
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 规则编辑器里那些「不算界面」的部分：文件名清洗、GitHub 提交链接、分类默认值、
 * 角标与开关的下标映射、从链接里猜规则名和包名。
 *
 * 它们原来跟编辑器表单挤在同一个文件里（685 行），改一个正则要滚过半屏界面代码；
 * 拆出来之后这些纯映射也能直接单测。
 */
internal fun githubRuleSubmissionUri(rule: RuleConfig): Uri {
    val folder = if (rule.category == RuleCategory.Link) "link" else "text"
    val safeName = rule.name.toRuleFileNamePart().ifBlank { "rule" }
    val safePackageName = rule.target.packageName.toRuleFileNamePart()
    val fileName = listOf(safeName, safePackageName).filter { it.isNotBlank() }.joinToString("_") + ".json"
    return Uri.Builder()
        .scheme("https")
        .authority("github.com")
        .appendPath("shinnaluo")
        .appendPath("HyperCopy_Rules")
        .appendPath("new")
        .appendPath("main")
        .appendPath(folder)
        .appendQueryParameter("filename", fileName)
        .appendQueryParameter("value", rule.toJson().toString(2))
        .appendQueryParameter("message", "Add $fileName")
        .build()
}


internal data class EditorDefaults(
    val name: String,
    val matchRegex: String,
    val parameterRegex: String,
    val targetTemplate: String,
    val packageName: String,
    val actionMode: RuleActionMode,
)

internal enum class CategoryOpenMode {
    DirectApp,
    Url,
}

internal fun defaultEditorValues(context: Context, category: RuleCategory, sourceUrl: String, targetUrl: String): EditorDefaults = when (category) {
    RuleCategory.Link -> EditorDefaults(
        name = ruleNameFromTarget(context, targetUrl),
        matchRegex = if (sourceUrl.isBlank()) ".*" else ".*${Regex.escape(sourceUrl)}.*",
        parameterRegex = ".*(.+).*",
        targetTemplate = targetUrl.ifBlank { "${'$'}{input}" },
        packageName = parsePackageName(targetUrl),
        actionMode = if (sourceUrl.isNotBlank()) RuleActionMode.WebViewResolveAndOpen else RuleActionMode.DirectOpen,
    )

    RuleCategory.Address -> EditorDefaults(
        name = context.getString(R.string.editor_default_address_name),
        matchRegex = "(?=.*(地址|省|市|区)).{10,}",
        parameterRegex = "(.+)",
        targetTemplate = "${'$'}{input}",
        packageName = "",
        actionMode = RuleActionMode.DirectOpen,
    )

    RuleCategory.Text -> EditorDefaults(
        name = "",
        matchRegex = "",
        parameterRegex = "(.+)",
        targetTemplate = "${'$'}{input}",
        packageName = "",
        actionMode = RuleActionMode.DirectOpen,
    )

    RuleCategory.Express -> EditorDefaults(
        name = "",
        matchRegex = "",
        parameterRegex = "",
        targetTemplate = "",
        packageName = "",
        actionMode = RuleActionMode.DirectOpen,
    )
}

internal fun openModeFromRule(rule: RuleConfig?, category: RuleCategory): CategoryOpenMode {
    if (category == RuleCategory.Link) return CategoryOpenMode.DirectApp
    return if (rule?.target?.template.isNullOrBlank() && !rule?.target?.packageName.isNullOrBlank()) {
        CategoryOpenMode.DirectApp
    } else {
        CategoryOpenMode.Url
    }
}

internal fun RuleCategory.labelRes(): Int = when (this) {
    RuleCategory.Link -> R.string.category_link
    RuleCategory.Text -> R.string.category_text
    RuleCategory.Address -> R.string.category_address
    RuleCategory.Express -> R.string.category_express
}

@Composable
internal fun ActionModeSelector(selected: RuleActionMode, onSelected: (RuleActionMode) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(SpacingSm)) {
        Text(text = stringResource(R.string.editor_action_mode), style = MiuixTheme.textStyles.headline1)
        TabRowWithContour(
            tabs = linkActionTabs(),
            selectedTabIndex = selected.tabIndex(),
            onTabSelected = { onSelected(ruleActionModeFromTab(it)) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun CategoryOpenModeSelector(selected: CategoryOpenMode, onSelected: (CategoryOpenMode) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(SpacingSm)) {
        Text(text = stringResource(R.string.editor_open_mode), style = MiuixTheme.textStyles.headline1)
        TabRowWithContour(
            tabs = categoryOpenModeTabs(),
            selectedTabIndex = selected.tabIndex(),
            onTabSelected = { onSelected(categoryOpenModeFromTab(it)) },
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

internal fun RuleActionMode.tabIndex(): Int = when (this) {
    RuleActionMode.ParseAndOpen -> 0
    RuleActionMode.DirectOpen -> 1
    RuleActionMode.WebViewResolveAndOpen -> 2
}

internal fun ruleActionModeFromTab(index: Int): RuleActionMode = when (index) {
    1 -> RuleActionMode.DirectOpen
    2 -> RuleActionMode.WebViewResolveAndOpen
    else -> RuleActionMode.ParseAndOpen
}

internal fun CategoryOpenMode.tabIndex(): Int = when (this) {
    CategoryOpenMode.DirectApp -> 0
    CategoryOpenMode.Url -> 1
}

internal fun categoryOpenModeFromTab(index: Int): CategoryOpenMode = when (index) {
    1 -> CategoryOpenMode.Url
    else -> CategoryOpenMode.DirectApp
}

internal fun ruleNameFromTarget(context: Context, targetUrl: String): String {
    val uri = runCatching { Uri.parse(targetUrl) }.getOrNull()
    return when {
        uri?.scheme?.isNotBlank() == true -> context.getString(R.string.editor_rule_name_from_scheme, uri.scheme)
        else -> context.getString(R.string.editor_rule_name_new)
    }
}

internal fun parsePackageName(targetUrl: String): String {
    return runCatching { Intent.parseUri(targetUrl, Intent.URI_INTENT_SCHEME).`package`.orEmpty() }.getOrDefault("")
}

internal fun List<String>.firstNonBlankOr(default: String): String = firstOrNull { it.isNotBlank() } ?: default

/**
 * 编辑器里「写错了就不该存」的那一类问题。
 *
 * 匹配正则写坏（少个括号、把 `\d` 写成 `\D{6}` 之类）以前能一路存进规则库：引擎那边
 * `cachedRegex` 编译失败就返回 null，规则永远不命中，而列表上它照样是绿色的「启用」。
 * 用户只会觉得「这功能对我这个网站失效了」，查不出原因。
 */
internal sealed interface EditorRegexProblem {
    /** 第几条匹配正则写不通，从 1 数起。 */
    data class Trigger(val index: Int) : EditorRegexProblem

    /** 第几条取码正则写不通，从 1 数起。 */
    data class Extraction(val index: Int) : EditorRegexProblem
}

/** 找出第一条编译不过的正则；全都写得通就返回 null。空串不算错：调用方会用 `.*` 兜底。 */
internal fun firstInvalidRegex(
    triggerRegexes: List<String>,
    extractionRegexes: List<String>,
): EditorRegexProblem? {
    triggerRegexes.forEachIndexed { index, pattern ->
        if (pattern.isNotBlank() && !isValidRegex(pattern)) return EditorRegexProblem.Trigger(index + 1)
    }
    extractionRegexes.forEachIndexed { index, pattern ->
        if (pattern.isNotBlank() && !isValidRegex(pattern)) return EditorRegexProblem.Extraction(index + 1)
    }
    return null
}

internal fun isValidRegex(pattern: String): Boolean = runCatching { Regex(pattern) }.isSuccess

/**
 * 取码正则里有没有捕获组。
 *
 * 引擎判「提取到参数」看的是有没有 `r1`、`r2` 这类键，而这些键只有捕获组才产得出来。
 * 于是 `.*` 这种写法编译得过、看着也像条正经正则，却让规则永远匹配不上——
 * 列表上它还是绿色「启用」，用户只会觉得「这个网站复制了没反应」。
 *
 * 多条取码正则里只要有一条带组就能取到参数，所以全部都没组才算问题。
 */
internal fun extractionHasNoCaptureGroup(extractionRegexes: List<String>): Boolean {
    val patterns = extractionRegexes.filter { it.isNotBlank() }
    if (patterns.isEmpty()) return false
    return patterns.none { captureGroupCount(it) > 0 }
}

/** 捕获组个数；写不通的正则当 0（那种情况由 [firstInvalidRegex] 先报）。 */
internal fun captureGroupCount(pattern: String): Int = captureGroupCountOrNull(pattern) ?: 0

/**
 * 编辑器里那几行取码正则，真正会存进规则的是哪几条。
 *
 * 空行一律丢掉；一条不剩时用默认的 `.*(.+).*`（一个捕获组，`r1` 拿得到值）。
 * 保存和「模板占位符体检」必须用同一份结果——体检按原始行数去数，用户多留一行空的，
 * 检查就以为有第二条正则，`${r2}` 明明取不到值也不报警；反过来，所有行都空着时
 * 体检又不知道保存时会补默认值，`${r1_1}` 会被误报成序号超范围。
 */
internal fun effectiveExtractionRegexes(rows: List<String>, usesExtraction: Boolean): List<String> =
    if (!usesExtraction) {
        emptyList()
    } else {
        rows.filter { it.isNotBlank() }.ifEmpty { listOf(".*(.+).*") }
    }
