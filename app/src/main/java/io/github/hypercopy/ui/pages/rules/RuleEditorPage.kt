package io.github.hypercopy.ui.pages.rules

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.clipboard.privileged.ActivityLaunchStrategy
import io.github.hypercopy.data.rules.effectivePriorities
import io.github.hypercopy.data.rules.extractionPatterns
import io.github.hypercopy.data.rules.RuleActionMode
import io.github.hypercopy.data.rules.RuleCategory
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.normalizedActionMode
import io.github.hypercopy.data.rules.launchIntentFor
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleTarget
import io.github.hypercopy.data.rules.TemplateIssueReason
import io.github.hypercopy.data.rules.templateIssues
import io.github.hypercopy.data.rules.RuleTargetType
import io.github.hypercopy.data.rules.toJson
import io.github.hypercopy.data.rules.triggerPatterns
import io.github.hypercopy.R
import io.github.hypercopy.ui.components.LoadingPage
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
import io.github.hypercopy.ui.framework.toastLong
import java.util.UUID
import io.github.hypercopy.data.AppIoScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.UploadCloud
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme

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
        LoadingPage()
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
    var smallWindow by remember { mutableStateOf(editingRule?.smallWindow ?: false) }
    var showPackagePicker by remember { mutableStateOf(false) }
    var showActivityPicker by remember { mutableStateOf(false) }
    // 判重、确认、落盘都在这一处（和导入的 RuleImportFlow 对称），页面只负责拼 RuleConfig
    val saveFlow = RuleEditorSaveFlow(
        repository = repository,
        scope = rememberCoroutineScope(),
        onSaved = {
            context.toast(R.string.rule_toast_saved)
            onBack()
        },
        onFailed = { context.toast(R.string.rule_toast_save_failed) },
    )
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
                    Icon(imageVector = MiuixIcons.Copy, contentDescription = stringResource(R.string.action_export_rule))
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
    ) { paddingValues, scrollModifier ->
        Column(
            // nestedScroll 必须挂在滚动容器外侧：放在 verticalScroll 后面就成了滚动节点的子节点，
            // 收不到滚动事件，页头的大标题永远不跟着收起来（其余二级页都是这个接法）
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .padding(PagePadding)
                .then(scrollModifier)
                .verticalScroll(rememberScrollState()),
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
                    // 系统超级岛的按钮只投递点击、拿不到长按，做不出「点按全屏 / 长按小窗」，
                    // 于是把选择落到规则上：同一个 App 从不同规则跳进来可以是两种开法
                    EditorSwitchRow(titleRes = R.string.editor_small_window_title, summaryRes = R.string.editor_small_window_summary, checked = smallWindow, onCheckedChange = { smallWindow = it })
                    RegexListEditor(
                        title = stringResource(R.string.editor_label_trigger_regexes),
                        values = triggerRegexes,
                        onChange = { index, value -> triggerRegexes[index] = value },
                        onAdd = { triggerRegexes += "" },
                        onRemove = { index -> if (triggerRegexes.size > 1) triggerRegexes.removeAt(index) },
                    )
                    Text(
                        text = stringResource(R.string.editor_trigger_all_of_hint),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.fillMaxWidth(),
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
                    // 非链接类要先选「怎么打开」，再填包名；链接类直接填。
                    // 包名这一格原来在两个分支里各抄了一遍（只差 label 的必填/选填），
                    // 现在只有一份，必填与否交给下面那个纯函数判。
                    if (category != RuleCategory.Link) {
                        CategoryOpenModeSelector(selected = openMode, onSelected = { openMode = it })
                    }
                    PackageNameField(
                        value = packageName,
                        onValueChange = { packageName = it },
                        labelRes = targetPackageLabelRes(category, openMode),
                        onPickClick = { showPackagePicker = true },
                    )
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
                        enabled = !saveFlow.saving,
                        onClick = {
                            // 正则写不通就先拦下：引擎编译失败会静默不命中，存进去只会变成一条
                            // 永远不触发、界面还显示「启用」的规则
                            val regexProblem = firstInvalidRegex(
                                triggerRegexes = triggerRegexes,
                                extractionRegexes = if (usesExtraction) extractionRegexes else emptyList(),
                            )
                            if (regexProblem != null) {
                                context.toast(
                                    when (regexProblem) {
                                        is EditorRegexProblem.Trigger ->
                                            context.getString(R.string.editor_regex_invalid_trigger, regexProblem.index)
                                        is EditorRegexProblem.Extraction ->
                                            context.getString(R.string.editor_regex_invalid_extraction, regexProblem.index)
                                    },
                                )
                                return@TextButton
                            }
                            // 正则编译得过不代表能取到参数：没有捕获组就没有 r1，引擎那边直接当没命中
                            if (usesExtraction && extractionHasNoCaptureGroup(extractionRegexes)) {
                                context.toastLong(context.getString(R.string.editor_regex_no_capture_group))
                                return@TextButton
                            }
                            // 模板里的占位符取不到值不会报错，只会拼出缺参数的链接：
                            // 提示一句但不拦，可选参数本来就可能留空
                            if (usesTemplate) {
                                // 用「真正会存下去的那几条」做体检：空白行保存时会被丢掉，
                                // 一条不剩时还会补默认正则。按原始行数去数会直接数错序号。
                                templateIssues(
                                    template = targetTemplate,
                                    extractionRegexes = effectiveExtractionRegexes(extractionRegexes, usesExtraction),
                                ).firstOrNull()?.let { issue ->
                                    context.toastLong(
                                        context.getString(
                                            when (issue.reason) {
                                                TemplateIssueReason.UnknownKey -> R.string.editor_template_unknown_key
                                                TemplateIssueReason.OutOfRange -> R.string.editor_template_out_of_range
                                            },
                                            issue.key,
                                        ),
                                    )
                                }
                            }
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
                                actionMode = normalizedActionMode(category, actionMode),
                                matchRegex = triggerRegexes.firstNonBlankOr(".*"),
                                parameterRegex = if (usesExtraction) extractionRegexes.firstNonBlankOr(".*(.+).*") else "",
                                triggerRegexes = triggerRegexes.filter { it.isNotBlank() }.ifEmpty { listOf(".*") },
                                extractionRegexes = effectiveExtractionRegexes(extractionRegexes, usesExtraction),
                                parseAfterRedirect = category == RuleCategory.Link && actionMode == RuleActionMode.WebViewResolveAndOpen && parseAfterRedirect,
                                clearClipboardAfterJump = clearClipboardAfterJump,
                                smallWindow = smallWindow,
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
                            ).withPreservedAuditFields(editingRule)
                            // 空正则 = 这条规则对所有复制都命中；内容和已有规则一样，则是存下去
                            // 才在列表上冒出「重复」角标。两种都由 saveFlow 在落盘前问一句。
                            saveFlow.submit(rule, blankTrigger = triggerRegexes.all { it.isBlank() })
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                    RuleSaveConfirmDialog(
                        pending = saveFlow.pending,
                        onDismiss = saveFlow::dismiss,
                        onConfirm = saveFlow::confirm,
                    )
                    if (packageName.isNotBlank()) {
                        TextButton(
                            text = stringResource(R.string.editor_action_test_jump),
                            onClick = {
                                // 和真实跳转用同一个组装函数：以前这里自己拼 ACTION_MAIN，
                                // 运行时走 toIntent（ACTION_VIEW），测试能开、实际不跳时看不出是谁的问题
                                val component = if (componentClass.isNotBlank()) "$packageName/$componentClass" else ""
                                val probe = launchIntentFor(packageName, component, packageManager = context.packageManager)
                                if (probe == null) {
                                    context.toast(R.string.toast_open_target_failed)
                                    return@TextButton
                                }
                                // 特权模式下这一步要 fork shell 并等它退出（上限 5 秒）：
                                // 放在点击回调里就是主线程干等，按钮点下去界面会僵住
                                AppIoScope.launch {
                                    ActivityLaunchStrategy.launch(context.applicationContext, probe)
                                }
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

internal fun String.toRuleFileNamePart(): String = trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")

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
        PlaceholderHelp("${'$'}{r1_url_dec_b64_dec}", stringResource(R.string.editor_placeholder_help_transform)),
        PlaceholderHelp("${'$'}{host}", stringResource(R.string.editor_placeholder_help_url_part)),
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


@Composable
internal fun linkActionTabs() = listOf(
    stringResource(R.string.editor_link_action_parse),
    stringResource(R.string.editor_link_action_direct),
    stringResource(R.string.editor_link_action_webview),
)

@Composable
internal fun categoryOpenModeTabs() = listOf(
    stringResource(R.string.rule_action_direct_open_app),
    stringResource(R.string.rule_action_open_url),
)

/**
 * 编辑已有规则时，把编辑器里没有入口的字段原样带回去。
 *
 * 这里的 `RuleConfig(...)` 是当场新建的，构造默认值里 `enabled = true`、`createdAt = now`：
 * 编辑一条**已停用**的规则（只是改个名字、修个正则）保存后，它会悄悄变回启用，开始参与匹配和跳转；
 * 同时创建时间被刷成「刚才那一下」，而「重复项清理」正是按创建时间留最早的那条——
 * 用户刚改好的那条会变成最新的，被当成多余项停用掉。
 *
 * 这两件事界面上都不会有任何提示，所以只能在这里补回来。新建规则（[original] 为 null）不受影响。
 */
internal fun RuleConfig.withPreservedAuditFields(original: RuleConfig?): RuleConfig =
    if (original == null) {
        this
    } else {
        copy(enabled = original.enabled, createdAt = original.createdAt)
    }

/**
 * 「目标包名」那一格的标题：什么时候是必填。
 *
 * 只有非链接类选了「直接打开某个 App」时包名才有意义且有必填要求；链接类与「用链接打开」
 * 都是选填。以前这条判断散在编辑页的两个分支里（同一个 `PackageNameField` 抄了两遍），
 * 现在收成一个能单测的纯函数。
 */
internal fun targetPackageLabelRes(category: RuleCategory, openMode: CategoryOpenMode): Int =
    if (category != RuleCategory.Link && openMode == CategoryOpenMode.DirectApp) {
        R.string.editor_label_package_name_required
    } else {
        R.string.editor_label_package_name_optional
    }
