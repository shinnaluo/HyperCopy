package io.github.hypercopy.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleCategory
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.systemlink.SystemLinkApp
import io.github.hypercopy.ui.framework.CardInnerPadding
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.DropdownImpl
import top.yukonga.miuix.kmp.basic.FloatingActionButton
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.ListPopupColumn
import top.yukonga.miuix.kmp.basic.PopupPositionProvider
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TabRowColors
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.extended.SelectAll
import top.yukonga.miuix.kmp.overlay.OverlayListPopup
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun RuleCategoryTabs(
    selectedCategory: RulePageCategory,
    onSelected: (RulePageCategory) -> Unit,
    modifier: Modifier = Modifier,
    includeSystem: Boolean = false,
    colors: TabRowColors = TabRowDefaults.tabRowColors(),
) {
    val titles = if (includeSystem) localRuleCategoryTabTitles else cloudRuleCategoryTabTitles
    TabRowWithContour(
        tabs = titles.map { stringResource(it) },
        selectedTabIndex = if (includeSystem) selectedCategory.tabIndex() else selectedCategory.cloudTabIndex(),
        onTabSelected = { onSelected(if (includeSystem) localRulePageCategoryFromTab(it) else cloudRulePageCategoryFromTab(it)) },
        modifier = modifier.fillMaxWidth(),
        colors = colors,
    )
}

@Composable
internal fun TestRuleCard(
    category: RulePageCategory,
    value: String,
    resultText: String,
    onValueChange: (String) -> Unit,
    onExecute: () -> Unit,
) {
    // 默认收起成一行：这只是偶尔用的工具，常驻展开会把整张规则列表挤到第二屏
    var expanded by remember { mutableStateOf(false) }
    Card {
        Column(modifier = Modifier.fillMaxWidth()) {
            SettingsRow(
                title = stringResource(R.string.rule_test_title, stringResource(category.titleRes())),
                summary = stringResource(R.string.rule_test_collapsed_summary),
                onClick = { expanded = !expanded },
                trailing = {
                    Icon(
                        imageVector = MiuixIcons.ChevronForward,
                        contentDescription = null,
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.rotate(if (expanded) 90f else 0f).size(16.dp),
                    )
                },
            )
            if (expanded) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(
                        start = CardInnerPadding,
                        end = CardInnerPadding,
                        bottom = CardInnerPadding,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    TextField(
                        value = value,
                        onValueChange = onValueChange,
                        modifier = Modifier.fillMaxWidth(),
                        label = stringResource(category.testHintRes()),
                        singleLine = false,
                        maxLines = 3,
                    )
                    Text(
                        text = resultText,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    TextButton(
                        text = stringResource(R.string.action_run_test),
                        onClick = onExecute,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
}

@Composable
internal fun SystemLinkHandlingCard(
    checked: Boolean,
    clearClipboardAfterJump: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClearClipboardAfterJumpChange: (Boolean) -> Unit,
) {
    Card {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            SwitchRow(
                title = stringResource(R.string.rule_system_link_title),
                summary = stringResource(R.string.rule_system_link_summary),
                checked = checked,
                onCheckedChange = { onCheckedChange(!checked) },
            )
            SwitchRow(
                title = stringResource(R.string.rule_system_clear_clipboard_title),
                summary = stringResource(R.string.rule_system_clear_clipboard_summary),
                checked = clearClipboardAfterJump,
                onCheckedChange = { onClearClipboardAfterJumpChange(!clearClipboardAfterJump) },
            )
        }
    }
}

@Composable
internal fun SystemLinkAppListCard(
    app: SystemLinkApp,
    onClick: () -> Unit,
    onAppEnabledChange: (Boolean) -> Unit,
) {
    Card {
        SettingsRow(
            title = app.label,
            summary = app.packageName,
            leading = { PackageIcon(packageName = app.packageName, modifier = Modifier.padding(end = 12.dp)) },
            onClick = onClick,
            trailing = {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = app.linkHandlingAllowed,
                        onCheckedChange = { onAppEnabledChange(!app.linkHandlingAllowed) },
                    )
                    SettingsArrow()
                }
            },
        )
    }
}

@Composable
internal fun SystemLinkDomainCard(
    app: SystemLinkApp,
    showHeader: Boolean = true,
    onAppEnabledChange: (Boolean) -> Unit,
    onDomainEnabledChange: (String, Boolean) -> Unit,
) {
    Card {
        Column(modifier = Modifier.fillMaxWidth().padding(CardInnerPadding), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (showHeader) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PackageIcon(packageName = app.packageName, modifier = Modifier.padding(end = 12.dp))
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(text = app.label, style = MiuixTheme.textStyles.headline1)
                        Text(
                            text = app.packageName,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(text = stringResource(R.string.rule_system_app_link_allowed), style = MiuixTheme.textStyles.body2)
                    Text(
                        text = stringResource(R.string.rule_system_app_link_allowed_summary),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Switch(
                    checked = app.linkHandlingAllowed,
                    onCheckedChange = { onAppEnabledChange(!app.linkHandlingAllowed) },
                )
            }
            app.domains.forEach { domain ->
                val isVerified = domain.state.equals("verified", ignoreCase = true)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(text = domain.host, style = MiuixTheme.textStyles.body2)
                        Text(
                            text = domain.state,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    Switch(
                        checked = if (isVerified) true else domain.enabled,
                        enabled = !isVerified,
                        onCheckedChange = {
                            if (!isVerified) onDomainEnabledChange(domain.host, !domain.enabled)
                        },
                    )
                }
            }
        }
    }
}

@Composable
internal fun EmptyRulesCard(category: RulePageCategory) {
    Card {
        Column(modifier = Modifier.fillMaxWidth().padding(CardInnerPadding), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(text = stringResource(R.string.rule_empty_title, stringResource(category.titleRes())), style = MiuixTheme.textStyles.title3)
            Text(
                text = stringResource(category.emptyDescriptionRes()),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
internal fun RuleSelectionBar(
    selectedCount: Int,
    allSelected: Boolean,
    modifier: Modifier = Modifier,
    onCloseClick: () -> Unit,
    onSelectAllClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onChangePackageClick: (() -> Unit)? = null,
    onMoveToGroupClick: (() -> Unit)? = null,
    onSetEnabledClick: ((Boolean) -> Unit)? = null,
) {
    // 一行放不下八个控件：之前所有动作挤在单 Row 里，标题被挤成一字一行的竖排。
    // 现在拆成「标题行 + 动作行」，动作只在真的选中了规则时出现。
    val hasBulkActions = selectedCount > 0 &&
        (onSetEnabledClick != null || onChangePackageClick != null || onMoveToGroupClick != null)
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onCloseClick,
                    minWidth = 32.dp,
                    minHeight = 32.dp,
                    cornerRadius = 16.dp,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Close,
                        contentDescription = stringResource(R.string.action_cancel_selection),
                        tint = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp),
                    )
                }
                Text(
                    text = if (selectedCount > 0) {
                        stringResource(R.string.rule_selected_count, selectedCount)
                    } else {
                        stringResource(R.string.rule_selection_hint)
                    },
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selectedCount > 0) {
                        MiuixTheme.colorScheme.onSurface
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 6.dp),
                )
                IconButton(
                    onClick = onSelectAllClick,
                    minWidth = 32.dp,
                    minHeight = 32.dp,
                    cornerRadius = 16.dp,
                ) {
                    Icon(
                        imageVector = MiuixIcons.SelectAll,
                        contentDescription = stringResource(
                            if (allSelected) R.string.action_select_none else R.string.action_select_all,
                        ),
                        tint = MiuixTheme.colorScheme.onSurface,
                        modifier = Modifier.size(16.dp),
                    )
                }
                if (selectedCount > 0) {
                    IconButton(
                        onClick = onDeleteClick,
                        minWidth = 32.dp,
                        minHeight = 32.dp,
                        cornerRadius = 16.dp,
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Delete,
                            contentDescription = stringResource(R.string.action_delete),
                            tint = MiuixTheme.colorScheme.onSurface,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
            if (hasBulkActions) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (onSetEnabledClick != null) {
                        TextButton(
                            text = stringResource(R.string.rule_action_enable),
                            onClick = { onSetEnabledClick(true) },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            text = stringResource(R.string.rule_action_disable),
                            onClick = { onSetEnabledClick(false) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (onChangePackageClick != null) {
                        TextButton(
                            text = stringResource(R.string.rule_action_change_package_short),
                            onClick = onChangePackageClick,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (onMoveToGroupClick != null) {
                        TextButton(
                            text = stringResource(R.string.rule_action_move_group_short),
                            onClick = onMoveToGroupClick,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
internal fun RuleEditBar(
    modifier: Modifier = Modifier,
    onCloseClick: () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(
                onClick = onCloseClick,
                minWidth = 32.dp,
                minHeight = 32.dp,
                cornerRadius = 16.dp,
            ) {
                Icon(
                    imageVector = MiuixIcons.Close,
                    contentDescription = stringResource(R.string.action_close),
                    tint = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier.size(16.dp),
                )
            }
            Text(
                text = stringResource(R.string.rule_sort_tip),
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 2,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RuleCard(
    rule: RuleConfig,
    selected: Boolean,
    selectionMode: Boolean,
    sortMode: Boolean,
    dragging: Boolean,
    dragOffsetY: Float,
    modifier: Modifier = Modifier,
    numberLabel: String? = null,
    badgeText: String? = null,
    onEnabledChange: (Boolean) -> Unit,
    onEditClick: () -> Unit,
    onLongClick: () -> Unit,
    onSelectionToggle: () -> Unit,
    onDragStart: () -> Unit,
    onDrag: (Float) -> Unit,
    onDragEnd: () -> Unit,
) {
    Card(
        modifier = modifier
            .zIndex(if (dragging) 1f else 0f)
            .graphicsLayer { translationY = dragOffsetY },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .let { rowModifier ->
                    if (sortMode) {
                        rowModifier
                    } else {
                        rowModifier.combinedClickable(
                            onClick = { if (selectionMode) onSelectionToggle() else onEditClick() },
                            onLongClick = onLongClick,
                        )
                    }
                }
                .padding(CardInnerPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PackageIcon(
                packageName = rule.target.packageName,
                modifier = Modifier.padding(end = 12.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (!numberLabel.isNullOrBlank()) {
                        Text(
                            text = numberLabel,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    }
                    Text(
                        text = rule.name,
                        style = MiuixTheme.textStyles.headline1,
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!badgeText.isNullOrBlank()) {
                        Text(
                            text = badgeText,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .background(MiuixTheme.colorScheme.primary)
                                .padding(horizontal = 8.dp, vertical = 1.dp),
                        )
                    }
                }
                Text(
                    text = stringResource(ruleActionLabelRes(rule)),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
            if (sortMode) {
                Icon(
                    imageVector = MiuixIcons.ListView,
                    contentDescription = stringResource(R.string.action_sort_rule),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier
                        .padding(start = 12.dp)
                        .size(24.dp)
                        .pointerInput(rule.id) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { onDragStart() },
                                onDragEnd = onDragEnd,
                                onDragCancel = onDragEnd,
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    onDrag(dragAmount.y)
                                },
                            )
                        },
                )
            } else if (selectionMode) {
                Checkbox(
                    state = if (selected) ToggleableState.On else ToggleableState.Off,
                    onClick = onSelectionToggle,
                    modifier = Modifier.padding(start = 12.dp),
                )
            }
            if (!selectionMode && !sortMode) {
                Switch(checked = rule.enabled, onCheckedChange = { onEnabledChange(!rule.enabled) })
                IconButton(
                    onClick = onEditClick,
                    minWidth = 32.dp,
                    minHeight = 32.dp,
                    cornerRadius = 16.dp,
                    backgroundColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.08f),
                    modifier = Modifier.padding(start = 10.dp),
                ) {
                    Icon(
                        imageVector = MiuixIcons.ChevronForward,
                        contentDescription = stringResource(R.string.action_edit),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
internal fun AddRuleMenu(
    category: RulePageCategory,
    modifier: Modifier = Modifier,
    onBrowserClick: () -> Unit,
    onLinkRuleClick: () -> Unit,
    onTextRuleClick: () -> Unit = {},
    onExpressRuleClick: () -> Unit,
) {
    var showPopup by remember { mutableStateOf(false) }
    val isDetail = category == RulePageCategory.Detail
    val items = if (isDetail) {
        listOf(
            stringResource(R.string.rule_menu_browser),
            stringResource(R.string.rule_menu_new_link),
            stringResource(R.string.rule_menu_new_text),
            stringResource(R.string.rule_menu_new_express),
        )
    } else {
        listOf(stringResource(R.string.rule_menu_browser), stringResource(R.string.action_add_rule))
    }

    Box(modifier = modifier) {
        FloatingActionButton(onClick = {
            if (isDetail || category == RulePageCategory.Link) showPopup = true else onExpressRuleClick()
        }) {
            Icon(
                imageVector = MiuixIcons.Add,
                contentDescription = stringResource(R.string.action_add_rule),
                tint = MiuixTheme.colorScheme.onPrimary,
                modifier = Modifier.size(28.dp),
            )
        }
        OverlayListPopup(
            show = showPopup && (isDetail || category == RulePageCategory.Link),
            // 按钮在左下角，菜单跟着左边界对齐才不会被屏幕边缘裁掉
            alignment = PopupPositionProvider.Align.Start,
            onDismissRequest = { showPopup = false },
        ) {
            ListPopupColumn {
                items.forEachIndexed { index, text ->
                    DropdownImpl(
                        text = text,
                        optionSize = items.size,
                        isSelected = false,
                        index = index,
                        onSelectedIndexChange = {
                            showPopup = false
                            if (isDetail) {
                                when (index) {
                                    0 -> onBrowserClick()
                                    1 -> onLinkRuleClick()
                                    2 -> onTextRuleClick()
                                    else -> onExpressRuleClick()
                                }
                            } else {
                                if (index == 0) onBrowserClick() else onLinkRuleClick()
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * 大类横向菜单栏：一、网盘类 / 二、媒体类 …，右侧带该大类的规则条数。
 */
@Composable
internal fun GroupCategoryMenuBar(
    categories: List<Pair<String, String>>,
    ordinals: Map<String, String>,
    selectedId: String?,
    counts: Map<String, Int>,
    modifier: Modifier = Modifier,
    systemSelected: Boolean = false,
    onSelectSystem: (() -> Unit)? = null,
    onSelect: (String) -> Unit,
) {
    Row(
        modifier = modifier.horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 「系统」原本独占一整行 TabRow，和下面的分类胶囊是同一层的导航，重复了一层。
        // 并到这一行里做首个胶囊，页面就少一条横条
        if (onSelectSystem != null) {
            CategoryChip(
                text = stringResource(R.string.category_system),
                selected = systemSelected,
                onClick = onSelectSystem,
            )
        }
        categories.forEach { (id, name) ->
            val count = counts[id] ?: 0
            CategoryChip(
                text = buildString {
                    append(name)
                    if (count > 0) append(" · ").append(count)
                },
                selected = id == selectedId && !systemSelected,
                onClick = { onSelect(id) },
            )
        }
    }
}

/** 分类胶囊：选中用中性深底 + 粗字，不再用主色块——整页的彩色应当只出现在底栏。 */
@Composable
private fun CategoryChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) {
                    MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                } else {
                    MiuixTheme.colorScheme.surfaceContainerHigh
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
            color = if (selected) {
                MiuixTheme.colorScheme.onSurface
            } else {
                MiuixTheme.colorScheme.onSurfaceVariantSummary
            },
            maxLines = 1,
        )
    }
}

/**
 * 大类竖向导航：一、网盘类 / 二、媒体类 … 顺序即优先级，纵向排列更像目录。
 */
@Composable
internal fun GroupCategorySideNav(
    categories: List<Pair<String, String>>,
    ordinals: Map<String, String>,
    selectedId: String?,
    counts: Map<String, Int>,
    modifier: Modifier = Modifier,
    onSelect: (String) -> Unit,
) {
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        categories.forEach { (id, name) ->
            val selected = id == selectedId
            val count = counts[id] ?: 0
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent,
                    )
                    .clickable { onSelect(id) }
                    .padding(horizontal = 6.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = ordinals[id]?.let { "$it、" } ?: "",
                    style = MiuixTheme.textStyles.body2,
                    color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    text = name,
                    style = MiuixTheme.textStyles.body2,
                    color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (count > 0) {
                    Text(
                        text = count.toString(),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.7f),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** 类别分区标题：网盘类 / 媒体类 / 购物类 … */
@Composable
internal fun RuleCategoryHeader(name: String, modifier: Modifier = Modifier) {
    Text(
        text = name,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp, bottom = 2.dp),
    )
}

/**
 * 分组标题：编号 + 平台名 + 「首选应用」一行说清，右侧直接给切换入口。
 * 组内第一条规则就是当前生效的那条（第一优先级）。
 */
@Composable
internal fun RuleGroupHeader(
    number: String?,
    name: String,
    count: Int,
    firstTargetLabel: String,
    effectivePackage: String,
    modifier: Modifier = Modifier,
    onChangeAppClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, top = 6.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!number.isNullOrBlank()) {
            Text(
                text = number,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(end = 8.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            // 组标题要比规则行标题略大一号，否则两者同字号，页面看起来是一堆平铺的黑字
            Text(text = name, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Text(
                text = if (effectivePackage.isBlank()) {
                    count.toString()
                } else {
                    stringResource(
                        R.string.rule_group_primary_summary,
                        firstTargetLabel.ifBlank { name },
                        effectivePackage,
                    )
                },
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onChangeAppClick != null) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    // 中性胶囊：这一行已经有一个标题和一串包名，再放一块蓝底按钮会抢走全部注意力
                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                    .clickable(onClick = onChangeAppClick)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.rule_group_switch_primary),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/**
 * 书籍目录页式的一条：编号 + 名称 + 右侧标注。
 * 组内优先级的层级靠左侧缩进和「第 N 优先级」小标题区分，同层多条 = 同层候选 App。
 */
/** 目录行左缩进：基准 + 每级步进。层级越深越靠右，但幅度控制在看得清又不至于和右侧断开。 */
private const val TocRowBaseIndent = 4
private const val TocRowIndentStep = 26

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RuleTocRow(
    numberLabel: String,
    title: String,
    supporting: String,
    trailingLabel: String,
    trailingHighlight: Boolean,
    enabled: Boolean,
    tierIndent: Int,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    expandable: Boolean = false,
    expanded: Boolean = false,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSelectionToggle: () -> Unit = {},
    onEnabledChange: (Boolean) -> Unit,
) {
    val guideColor = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.22f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            // 分组视图里选中后必须有底色，否则长按选了哪一条完全看不出来
            .background(if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
            // 缩进的行在左侧补一条引导线，层级是「挂在上一条下面」而不是凭空右移
            .drawBehind {
                if (tierIndent <= 0) return@drawBehind
                val lineX = (TocRowBaseIndent + (tierIndent - 1) * TocRowIndentStep).dp.toPx() + 5.dp.toPx()
                drawRoundRect(
                    color = guideColor,
                    topLeft = Offset(lineX, 8.dp.toPx()),
                    size = Size(2.dp.toPx(), size.height - 16.dp.toPx()),
                    cornerRadius = CornerRadius(1.dp.toPx()),
                )
            }
            .combinedClickable(
                onClick = { if (selectionMode) onSelectionToggle() else onClick() },
                onLongClick = onLongClick,
            )
            .padding(
                start = (TocRowBaseIndent + tierIndent * TocRowIndentStep).dp,
                end = 4.dp,
                top = 5.dp,
                bottom = 5.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            // 这一行必须撑满可用宽度，否则点线只按内容量长，标题和开关之间会留出一大片空白
            Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = numberLabel,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(end = 6.dp),
                )
                Text(
                    text = title,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (enabled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 180.dp),
                )
                // 合并行（同一个 App 多条规则）右侧给个展开箭头，提示点一下能看到全部
                if (expandable) {
                    Text(
                        text = if (expanded) "▾" else "▸",
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
                // 原来是目录页那种点线，列表一长满屏都是小圆点；直接把剩余宽度留成空白更干净
                Spacer(modifier = Modifier.weight(1f))
                if (trailingLabel.isNotBlank()) {
                    Text(
                        text = trailingLabel,
                        style = MiuixTheme.textStyles.body2,
                        color = if (trailingHighlight) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        modifier = Modifier.padding(end = 10.dp),
                    )
                }
            }
            if (supporting.isNotBlank()) {
                Text(
                    text = supporting,
                    style = MiuixTheme.textStyles.body2,
                    color = if (enabled) MiuixTheme.colorScheme.onSurfaceVariantSummary else MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.6f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (selectionMode) {
            Checkbox(
                state = if (selected) ToggleableState.On else ToggleableState.Off,
                onClick = onSelectionToggle,
                modifier = Modifier.padding(start = 8.dp),
            )
        } else {
            Switch(checked = enabled, onCheckedChange = { onEnabledChange(!enabled) })
        }
    }
}

/** 目录里的优先级小标题：只在「备选」层出现一次，首选那层由组标题交代。 */
@Composable
internal fun RuleTierHeader(
    label: String,
    detail: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, top = 12.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        if (detail.isNotBlank()) {
            Text(
                text = " · " + detail,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.8f),
            )
        }
    }
}
