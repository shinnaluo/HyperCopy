package io.github.hypercopy.ui.pages.rules

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.clipboard.privileged.ActivityLaunchStrategy
import io.github.hypercopy.data.rules.effectivePriorities
import io.github.hypercopy.data.rules.extractionPatterns
import io.github.hypercopy.data.rules.RuleActionMode
import io.github.hypercopy.data.rules.RuleCategory
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleDuplicates
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleTarget
import io.github.hypercopy.data.rules.RuleTargetType
import io.github.hypercopy.data.rules.toJson
import io.github.hypercopy.data.rules.triggerPatterns
import io.github.hypercopy.R
import io.github.hypercopy.ui.components.ActivityPickerDialog
import io.github.hypercopy.ui.components.PackagePickerDialog
import io.github.hypercopy.ui.components.SmallIconButton
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.toast
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.Forward
import top.yukonga.miuix.kmp.icon.extended.UploadCloud
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

@Composable
fun RuleEditorPage(
    ruleId: String,
    initialCategory: RuleCategory,
    initialSourceUrl: String,
    initialTargetUrl: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val repository = remember { RuleRepository(context.applicationContext) }
    // 编辑已有规则时要先把这一条从规则库里读出来：读盘和 JSON 解析都放到 IO 线程，
    // 读完再渲染表单。以前这一步写在首帧组合的 remember 里，规则库一大，进编辑页就会卡一下。
    var editingRule by remember(ruleId) { mutableStateOf<RuleConfig?>(null) }
    // 新建规则没有要读的东西，直接算就绪，不必多闪一帧进度圈
    var ruleLoaded by remember(ruleId) { mutableStateOf(ruleId.isBlank()) }
    LaunchedEffect(ruleId) {
        if (ruleId.isNotBlank()) {
            editingRule = withContext(Dispatchers.IO) {
                repository.readRules().firstOrNull { it.id == ruleId }
            }
            ruleLoaded = true
        }
    }
    if (!ruleLoaded) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }
    RuleEditorForm(
        ruleId = ruleId,
        initialCategory = initialCategory,
        initialSourceUrl = initialSourceUrl,
        initialTargetUrl = initialTargetUrl,
        editingRule = editingRule,
        onBack = onBack,
    )
}

/** 表单本体：规则已读好之后才进来，这里只负责编辑与保存。 */
@Composable
private fun RuleEditorForm(
    ruleId: String,
    initialCategory: RuleCategory,
    initialSourceUrl: String,
    initialTargetUrl: String,
    editingRule: RuleConfig?,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val repository = remember { RuleRepository(context.applicationContext) }
    val category = editingRule?.category ?: initialCategory
    val defaults = remember(category, initialSourceUrl, initialTargetUrl) {
        defaultEditorValues(context, category, initialSourceUrl, initialTargetUrl)
    }
    var name by remember { mutableStateOf(editingRule?.name ?: defaults.name) }
    val triggerRegexes = remember(editingRule?.id) { mutableStateListOf(*(editingRule?.triggerPatterns() ?: listOf(defaults.matchRegex)).toTypedArray()) }
    val extractionRegexes = remember(editingRule?.id) { mutableStateListOf(*(editingRule?.extractionPatterns() ?: listOf(defaults.parameterRegex)).toTypedArray()) }
    var targetTemplate by remember { mutableStateOf(editingRule?.target?.template ?: defaults.targetTemplate) }
    var packageName by remember { mutableStateOf(editingRule?.target?.packageName ?: defaults.packageName) }
    var openMode by remember { mutableStateOf(openModeFromRule(editingRule, category)) }
    var actionMode by remember { mutableStateOf(editingRule?.actionMode ?: defaults.actionMode) }
    var parseAfterRedirect by remember { mutableStateOf(editingRule?.parseAfterRedirect ?: false) }
    var clearClipboardAfterJump by remember { mutableStateOf(editingRule?.clearClipboardAfterJump ?: false) }
    var showPackagePicker by remember { mutableStateOf(false) }
    var showActivityPicker by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf(false) }
    // 落盘前需要用户再确认一次的情况：触发正则空着（等于全命中）、或者内容和已有规则一模一样
    var pendingSave by remember { mutableStateOf<PendingSave?>(null) }
    val scope = rememberCoroutineScope()

    /**
     * 落盘统一走这里：读写都在 IO 上，成功才返回上一页。
     *
     * 以前这一步直接在点击回调里 `saveRule`，读全库 JSON 加写盘全在 UI 线程上；
     * 规则一多，点保存能看见明显顿一下。
     */
    fun persist(rule: RuleConfig) {
        saving = true
        scope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { repository.saveRule(rule) }.isSuccess }
            saving = false
            if (saved) {
                context.toast(R.string.rule_toast_saved)
                onBack()
            } else {
                context.toast(R.string.rule_toast_save_failed)
            }
        }
    }
    // 只存类名，落库时再和当前包名拼成 pkg/cls，换包名不会留下旧包的组件
    var componentClass by remember { mutableStateOf(editingRule?.target?.component?.substringAfterLast('/').orEmpty()) }
    val isLinkDirectOpen = category == RuleCategory.Link && actionMode == RuleActionMode.DirectOpen
    val isCategoryDirectAppOpen = category != RuleCategory.Link && openMode == CategoryOpenMode.DirectApp
    val isCategoryUrlOpen = category != RuleCategory.Link && openMode == CategoryOpenMode.Url
    val usesExtraction = when {
        category == RuleCategory.Link -> actionMode == RuleActionMode.ParseAndOpen
            || isLinkDirectOpen
            || (actionMode == RuleActionMode.WebViewResolveAndOpen && parseAfterRedirect)
        else -> openMode == CategoryOpenMode.Url
    }
    val usesTemplate = usesExtraction || isLinkDirectOpen

    SecondaryPageScaffold(
        title = stringResource(
            if (editingRule == null) R.string.editor_title_add else R.string.editor_title_edit,
            stringResource(category.labelRes()),
        ),
        onBack = onBack,
        actions = {
            if (editingRule != null) {
                IconButton(
                    onClick = {
                        val copied = AppClipboard.copyVerified(
                            context = context,
                            text = editingRule.toJson().toString(2),
                        )
                        context.toast(if (copied) R.string.rule_toast_exported else R.string.clipboard_copy_failed)
                    },
                ) {
                    Icon(imageVector = MiuixIcons.Forward, contentDescription = stringResource(R.string.action_export_rule))
                }
                IconButton(
                    onClick = {
                        context.startActivity(Intent(Intent.ACTION_VIEW, githubRuleSubmissionUri(editingRule)))
                    },
                ) {
                    Icon(imageVector = MiuixIcons.UploadCloud, contentDescription = stringResource(R.string.action_share_rule))
                }
            }
        },
    ) { paddingValues, _ ->
        Column(
            modifier = Modifier.fillMaxSize().padding(paddingValues).padding(PagePadding).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(SpacingMd),
        ) {
            Card {
                Column(modifier = Modifier.fillMaxWidth().padding(CardInnerPadding), verticalArrangement = Arrangement.spacedBy(SpacingSm)) {
                    TextField(value = name, onValueChange = { name = it }, label = stringResource(R.string.editor_label_name), singleLine = true, modifier = Modifier.fillMaxWidth())
                    if (category == RuleCategory.Link) {
                        ActionModeSelector(selected = actionMode, onSelected = { actionMode = it })
                        if (actionMode == RuleActionMode.WebViewResolveAndOpen) {
                            EditorSwitchRow(titleRes = R.string.editor_parse_after_redirect, summaryRes = R.string.editor_parse_after_redirect_summary, checked = parseAfterRedirect, onCheckedChange = { parseAfterRedirect = it })
                        }
                    }
                    EditorSwitchRow(titleRes = R.string.rule_system_clear_clipboard_title, summaryRes = R.string.editor_clear_clipboard_after_jump_summary, checked = clearClipboardAfterJump, onCheckedChange = { clearClipboardAfterJump = it })
                    RegexListEditor(
                        title = stringResource(R.string.editor_label_trigger_regexes),
                        values = triggerRegexes,
                        onChange = { index, value -> triggerRegexes[index] = value },
                        onAdd = { triggerRegexes += "" },
                        onRemove = { index -> if (triggerRegexes.size > 1) triggerRegexes.removeAt(index) },
                    )
                    if (usesExtraction) {
                        RegexListEditor(
                            title = stringResource(R.string.editor_label_extraction_regexes),
                            values = extractionRegexes,
                            onChange = { index, value -> extractionRegexes[index] = value },
                            onAdd = { extractionRegexes += "" },
                            onRemove = { index -> if (extractionRegexes.size > 1) extractionRegexes.removeAt(index) },
                        )
                    }
                    if (usesTemplate) {
                        TextField(
                            value = targetTemplate,
                            onValueChange = { targetTemplate = it },
                            label = stringResource(if (category == RuleCategory.Link) R.string.editor_label_target_template else R.string.editor_label_open_content_template),
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (category == RuleCategory.Link) {
                        PackageNameField(
                            value = packageName,
                            onValueChange = { packageName = it },
                            labelRes = R.string.editor_label_package_name_optional,
                            onPickClick = { showPackagePicker = true },
                        )
                    } else {
                        CategoryOpenModeSelector(selected = openMode, onSelected = { openMode = it })
                        if (openMode == CategoryOpenMode.DirectApp) {
                            PackageNameField(
                                value = packageName,
                                onValueChange = { packageName = it },
                                labelRes = R.string.editor_label_package_name_required,
                                onPickClick = { showPackagePicker = true },
                            )
                        } else {
                            PackageNameField(
                                value = packageName,
                                onValueChange = { packageName = it },
                                labelRes = R.string.editor_label_package_name_optional,
                                onPickClick = { showPackagePicker = true },
                            )
                        }
                    }
                    if (packageName.isNotBlank()) {
                        TargetComponentRow(
                            className = componentClass,
                            onPick = { showActivityPicker = true },
                            onClear = { componentClass = "" },
                        )
                    }
                    // 层号以前只存在于规则文件里，界面上完全看不到：同一分组里谁先试完全靠猜
                    EditorLayerHint(layer = editingRule?.let { listOf(it).effectivePriorities().first() } ?: 0)
                    TextButton(
                        text = stringResource(R.string.action_save_rule),
                        // 读写都在 IO 上，落盘期间把按钮关掉，避免连点存出两条
                        enabled = !saving,
                        onClick = {
                            if (isLinkDirectOpen && targetTemplate.isBlank() && packageName.isBlank()) {
                                context.toast(R.string.rule_toast_template_or_package_required)
                                return@TextButton
                            }
                            if (isCategoryDirectAppOpen && packageName.isBlank()) {
                                context.toast(R.string.rule_toast_package_required)
                                return@TextButton
                            }
                            val savedPackage = if (category == RuleCategory.Link || isCategoryUrlOpen || isCategoryDirectAppOpen) packageName else ""
                            val rule = RuleConfig(
                                id = editingRule?.id ?: ruleId.ifBlank { UUID.randomUUID().toString() },
                                name = name.ifBlank { context.getString(R.string.rule_unnamed) },
                                category = category,
                                actionMode = if (category == RuleCategory.Link) actionMode else RuleActionMode.DirectOpen,
                                matchRegex = triggerRegexes.firstNonBlankOr(".*"),
                                parameterRegex = if (usesExtraction) extractionRegexes.firstNonBlankOr(".*(.+).*") else "",
                                triggerRegexes = triggerRegexes.filter { it.isNotBlank() }.ifEmpty { listOf(".*") },
                                extractionRegexes = if (usesExtraction) extractionRegexes.filter { it.isNotBlank() }.ifEmpty { listOf(".*(.+).*") } else emptyList(),
                                parseAfterRedirect = category == RuleCategory.Link && actionMode == RuleActionMode.WebViewResolveAndOpen && parseAfterRedirect,
                                clearClipboardAfterJump = clearClipboardAfterJump,
                                target = RuleTarget(
                                    type = if (targetTemplate.startsWith("intent://", true)) RuleTargetType.Intent else RuleTargetType.Url,
                                    template = if (usesTemplate) targetTemplate else "",
                                    packageName = savedPackage,
                                    component = if (componentClass.isNotBlank() && savedPackage.isNotBlank()) "$savedPackage/$componentClass" else "",
                                ),
                                // 保留原有分组和层号：以前只留分组，编辑一次 priority 就归零，
                                // 得等下一次重排才补回来，中间这段时间顺序是乱的
                                groupKey = editingRule?.groupKey,
                                priority = editingRule?.priority ?: 0,
                            )
                            // 空正则 = 这条规则对所有复制都命中；内容和已有规则一样，则是存下去
                            // 才在列表上冒出「重复」角标。两种都在落盘前问一句。
                            val blankTrigger = triggerRegexes.all { it.isBlank() }
                            saving = true
                            scope.launch {
                                val existing = withContext(Dispatchers.IO) {
                                    runCatching { repository.readRules() }.getOrDefault(emptyList())
                                }
                                val duplicate = existing.firstOrNull {
                                    it.id != rule.id && RuleDuplicates.sameBody(it, rule)
                                }
                                saving = false
                                if (blankTrigger || duplicate != null) {
                                    pendingSave = PendingSave(rule, blankTrigger, duplicate?.name)
                                } else {
                                    persist(rule)
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                    pendingSave?.let { pending ->
                        WindowDialog(
                            title = stringResource(R.string.editor_confirm_save_title),
                            summary = buildList {
                                if (pending.blankTrigger) add(stringResource(R.string.editor_confirm_blank_trigger))
                                pending.duplicateName?.let { add(stringResource(R.string.editor_confirm_duplicate, it)) }
                            }.joinToString("\n\n"),
                            show = true,
                            onDismissRequest = { pendingSave = null },
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(SpacingSm), modifier = Modifier.fillMaxWidth()) {
                                TextButton(
                                    text = stringResource(R.string.action_keep_editing),
                                    onClick = { pendingSave = null },
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(
                                    text = stringResource(R.string.action_save_anyway),
                                    onClick = {
                                        val rule = pending.rule
                                        pendingSave = null
                                        persist(rule)
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.textButtonColorsPrimary(),
                                )
                            }
                        }
                    }
                    if (packageName.isNotBlank()) {
                        TextButton(
                            text = stringResource(R.string.editor_action_test_jump),
                            onClick = {
                                val probe = if (componentClass.isNotBlank()) {
                                    Intent(Intent.ACTION_MAIN).setComponent(ComponentName(packageName, componentClass))
                                } else {
                                    context.packageManager.getLaunchIntentForPackage(packageName)
                                }
                                if (probe == null) {
                                    context.toast(R.string.toast_open_target_failed)
                                    return@TextButton
                                }
                                ActivityLaunchStrategy.launch(context, probe.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            PlaceholderHelpCard()
        }
    }

    PackagePickerDialog(
        show = showPackagePicker,
        title = stringResource(R.string.rule_package_picker_title),
        onDismissRequest = { showPackagePicker = false },
        onPick = { pickedPackage ->
            if (pickedPackage != packageName) componentClass = ""
            packageName = pickedPackage
            showPackagePicker = false
        },
    )

    ActivityPickerDialog(
        show = showActivityPicker,
        packageName = packageName,
        selectedClassName = componentClass,
        onDismissRequest = { showActivityPicker = false },
        onPick = { pickedClass ->
            componentClass = pickedClass
            showActivityPicker = false
        },
    )
}

@Composable
private fun PackageNameField(
    value: String,
    onValueChange: (String) -> Unit,
    labelRes: Int,
    onPickClick: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SpacingSm)) {
        TextField(
            value = value,
            onValueChange = onValueChange,
            label = stringResource(labelRes),
            singleLine = true,
            modifier = Modifier.weight(1f),
        )
        SmallIconButton(
            icon = MiuixIcons.Edit,
            contentDescription = stringResource(R.string.rule_action_change_package),
            onClick = onPickClick,
        )
    }
}

/**
 * 层号提示：只回答一个问题——这条规则在同一分组里第几个被尝试。
 *
 * 层号来自 [effectivePriorities]，和运行时 `resolveRule` 的遍历顺序一致；
 * 新建的规则还没落库，排不出层，就说清楚保存后会归到所在分组。
 */
@Composable
private fun EditorLayerHint(layer: Int) {
    Text(
        text = if (layer > 0) {
            stringResource(R.string.editor_layer_hint, layer)
        } else {
            stringResource(R.string.editor_layer_hint_new)
        },
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

@Composable
private fun TargetComponentRow(
    className: String,
    onPick: () -> Unit,
    onClear: () -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(SpacingSm)) {
        Column(
            modifier = Modifier.weight(1f).clickable(onClick = onPick),
            verticalArrangement = Arrangement.spacedBy(SpacingXs),
        ) {
            Text(text = stringResource(R.string.editor_label_target_component), style = MiuixTheme.textStyles.headline1)
            Text(
                text = if (className.isBlank()) {
                    stringResource(R.string.editor_target_component_default)
                } else {
                    className
                },
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        if (className.isNotBlank()) {
            TextButton(text = stringResource(R.string.action_delete), onClick = onClear)
        }
        TextButton(text = stringResource(R.string.editor_action_pick_component), onClick = onPick)
    }
}

private fun githubRuleSubmissionUri(rule: RuleConfig): Uri {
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

private fun String.toRuleFileNamePart(): String = trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")

/**
 * 编辑卡片里的开关行。
 *
 * 以前「清空剪贴板」「跟随跳转解析」各写了一份一模一样的 `Row + Column + Switch`，
 * 字号、间隙、开关位置全靠两份手工复制保持一致。这里只留一份，让调用方传文案。
 *
 * 不直接用设置页的 `SwitchRow`：那个自带 `SettingsItemMargin`（上下左右各 14dp），
 * 塞进编辑卡片会比其他输入框多缩进一截。
 */
@Composable
private fun EditorSwitchRow(
    titleRes: Int,
    summaryRes: Int,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SpacingMd),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SpacingXs)) {
            Text(text = stringResource(titleRes), style = MiuixTheme.textStyles.headline1)
            Text(text = stringResource(summaryRes), style = MiuixTheme.textStyles.body2)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun RegexListEditor(
    title: String,
    values: List<String>,
    onChange: (Int, String) -> Unit,
    onAdd: () -> Unit,
    onRemove: (Int) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(SpacingSm)) {
        Text(text = title, style = MiuixTheme.textStyles.headline1)
        values.forEachIndexed { index, value ->
            Row(horizontalArrangement = Arrangement.spacedBy(SpacingSm), verticalAlignment = Alignment.CenterVertically) {
                TextField(
                    value = value,
                    onValueChange = { onChange(index, it) },
                    label = "${title} ${index + 1}",
                    maxLines = 3,
                    modifier = Modifier.weight(1f),
                )
                if (values.size > 1) TextButton(text = stringResource(R.string.action_delete), onClick = { onRemove(index) })
            }
        }
        TextButton(text = stringResource(R.string.editor_action_add_regex), onClick = onAdd, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun PlaceholderHelpCard() {
    val context = LocalContext.current
    val placeholders = listOf(
        PlaceholderHelp("${'$'}{input}", stringResource(R.string.editor_placeholder_help_input)),
        PlaceholderHelp("${'$'}{url:input}", stringResource(R.string.editor_placeholder_help_url_input)),
        PlaceholderHelp("${'$'}{urlenc:input}", stringResource(R.string.editor_placeholder_help_urlenc)),
        PlaceholderHelp("${'$'}{redirectUrl}", stringResource(R.string.editor_placeholder_help_redirect)),
        PlaceholderHelp("${'$'}{r1}", stringResource(R.string.editor_placeholder_help_regex)),
        PlaceholderHelp("${'$'}{r1_2}", stringResource(R.string.editor_placeholder_help_regex_group)),
        PlaceholderHelp("${'$'}{raw:r1}", stringResource(R.string.editor_placeholder_help_raw)),
        PlaceholderHelp("${'$'}{code}", stringResource(R.string.editor_placeholder_help_code)),
    )
    Card {
        Column(modifier = Modifier.fillMaxWidth().padding(CardInnerPadding), verticalArrangement = Arrangement.spacedBy(SpacingSm)) {
            Text(text = stringResource(R.string.editor_placeholder_help_title), style = MiuixTheme.textStyles.headline1)
            Text(text = stringResource(R.string.editor_placeholder_help_copy_hint), style = MiuixTheme.textStyles.body2)
            placeholders.forEach { item ->
                Text(
                    text = item.description,
                    style = MiuixTheme.textStyles.body2,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            // 不传 label：走默认的自家前缀，hook 才不会把这次复制当成用户复制再弹一次岛
                            AppClipboard.copyVerified(context, item.placeholder)
                            context.toast(context.getString(R.string.editor_placeholder_copied, item.placeholder))
                        }
                        .padding(vertical = SpacingXs),
                )
            }
        }
    }
}

private data class PlaceholderHelp(val placeholder: String, val description: String)

private data class EditorDefaults(
    val name: String,
    val matchRegex: String,
    val parameterRegex: String,
    val targetTemplate: String,
    val packageName: String,
    val actionMode: RuleActionMode,
)

private enum class CategoryOpenMode {
    DirectApp,
    Url,
}

@Composable
private fun linkActionTabs() = listOf(
    stringResource(R.string.editor_link_action_parse),
    stringResource(R.string.editor_link_action_direct),
    stringResource(R.string.editor_link_action_webview),
)

@Composable
private fun categoryOpenModeTabs() = listOf(
    stringResource(R.string.rule_action_direct_open_app),
    stringResource(R.string.rule_action_open_url),
)

private fun defaultEditorValues(context: Context, category: RuleCategory, sourceUrl: String, targetUrl: String): EditorDefaults = when (category) {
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

private fun openModeFromRule(rule: RuleConfig?, category: RuleCategory): CategoryOpenMode {
    if (category == RuleCategory.Link) return CategoryOpenMode.DirectApp
    return if (rule?.target?.template.isNullOrBlank() && !rule?.target?.packageName.isNullOrBlank()) {
        CategoryOpenMode.DirectApp
    } else {
        CategoryOpenMode.Url
    }
}

private fun RuleCategory.labelRes(): Int = when (this) {
    RuleCategory.Link -> R.string.category_link
    RuleCategory.Text -> R.string.category_text
    RuleCategory.Address -> R.string.category_address
    RuleCategory.Express -> R.string.category_express
}

@Composable
private fun ActionModeSelector(selected: RuleActionMode, onSelected: (RuleActionMode) -> Unit) {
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
private fun CategoryOpenModeSelector(selected: CategoryOpenMode, onSelected: (CategoryOpenMode) -> Unit) {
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

private fun RuleActionMode.tabIndex(): Int = when (this) {
    RuleActionMode.ParseAndOpen -> 0
    RuleActionMode.DirectOpen -> 1
    RuleActionMode.WebViewResolveAndOpen -> 2
}

private fun ruleActionModeFromTab(index: Int): RuleActionMode = when (index) {
    1 -> RuleActionMode.DirectOpen
    2 -> RuleActionMode.WebViewResolveAndOpen
    else -> RuleActionMode.ParseAndOpen
}

private fun CategoryOpenMode.tabIndex(): Int = when (this) {
    CategoryOpenMode.DirectApp -> 0
    CategoryOpenMode.Url -> 1
}

private fun categoryOpenModeFromTab(index: Int): CategoryOpenMode = when (index) {
    1 -> CategoryOpenMode.Url
    else -> CategoryOpenMode.DirectApp
}

private fun ruleNameFromTarget(context: Context, targetUrl: String): String {
    val uri = runCatching { Uri.parse(targetUrl) }.getOrNull()
    return when {
        uri?.scheme?.isNotBlank() == true -> context.getString(R.string.editor_rule_name_from_scheme, uri.scheme)
        else -> context.getString(R.string.editor_rule_name_new)
    }
}

private fun parsePackageName(targetUrl: String): String {
    return runCatching { Intent.parseUri(targetUrl, Intent.URI_INTENT_SCHEME).`package`.orEmpty() }.getOrDefault("")
}

private fun List<String>.firstNonBlankOr(default: String): String = firstOrNull { it.isNotBlank() } ?: default

/** 保存前的待确认项：[blankTrigger] 触发正则空着，[duplicateName] 是撞上的那条规则的名字。 */
private data class PendingSave(
    val rule: RuleConfig,
    val blankTrigger: Boolean,
    val duplicateName: String?,
)
