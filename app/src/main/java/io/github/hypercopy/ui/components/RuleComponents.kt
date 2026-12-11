package io.github.hypercopy.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.systemlink.SystemLinkApp
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.ChipHeight
import io.github.hypercopy.ui.framework.ChipLabelSize
import io.github.hypercopy.ui.framework.RowHighlightRadius
import io.github.hypercopy.ui.framework.RuleGroupTitleSize
import io.github.hypercopy.ui.framework.RuleTitleSize
import io.github.hypercopy.ui.framework.TocRowVerticalPadding
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.TabRowColors
import top.yukonga.miuix.kmp.basic.TabRowDefaults
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.extended.SelectAll
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun RuleCategoryTabs(
    selectedCategory: RulePageCategory,
    onSelected: (RulePageCategory) -> Unit,
    modifier: Modifier = Modifier,
    colors: TabRowColors = TabRowDefaults.tabRowColors(),
) {
    // 只剩云规则页在用（链接 / 文本两种），本地页的分类已并入胶囊行
    TabRowWithContour(
        tabs = cloudRuleCategoryTabTitles.map { stringResource(it) },
        selectedTabIndex = selectedCategory.cloudTabIndex(),
        onTabSelected = { onSelected(cloudRulePageCategoryFromTab(it)) },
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
                    verticalArrangement = Arrangement.spacedBy(8.dp),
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
internal fun EmptyRulesCard(category: RulePageCategory) {
    Card {
        Column(modifier = Modifier.fillMaxWidth().padding(CardInnerPadding)) {
            EmptyTextBlock(
                title = stringResource(R.string.rule_empty_title, stringResource(category.titleRes())),
                summary = stringResource(category.emptyDescriptionRes()),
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onCloseClick,
                    minWidth = ChipHeight,
                    minHeight = ChipHeight,
                    cornerRadius = ChipHeight / 2,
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
                    fontSize = RuleTitleSize,
                    fontWeight = FontWeight.SemiBold,
                    color = if (selectedCount > 0) {
                        MiuixTheme.colorScheme.onSurface
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 8.dp),
                )
                IconButton(
                    onClick = onSelectAllClick,
                    minWidth = ChipHeight,
                    minHeight = ChipHeight,
                    cornerRadius = ChipHeight / 2,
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
                        minWidth = ChipHeight,
                        minHeight = ChipHeight,
                        cornerRadius = ChipHeight / 2,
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                minWidth = ChipHeight,
                minHeight = ChipHeight,
                cornerRadius = ChipHeight / 2,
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
                fontSize = ChipLabelSize,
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
    /** 累计命中次数，0 不显示。 */
    hitCount: Int = 0,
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                // 命中次数只在这条规则真的用过之后才出现：一直没生效的规则不该被一条「0 次」占位
                if (hitCount > 0) {
                    Text(
                        text = stringResource(R.string.rule_hit_count, hitCount),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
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
                    minWidth = ChipHeight,
                    minHeight = ChipHeight,
                    cornerRadius = ChipHeight / 2,
                    backgroundColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.08f),
                    modifier = Modifier.padding(start = 12.dp),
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
/**
 * 大类横向菜单栏：一、网盘类 / 二、媒体类 …，右侧带该大类的规则条数。
 */
@Composable
internal fun GroupCategoryMenuBar(
    categories: List<Pair<String, String>>,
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
            .padding(horizontal = 12.dp, vertical = 8.dp),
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

/** 类别分区标题：网盘类 / 媒体类 / 购物类 … */
@Composable
internal fun RuleCategoryHeader(name: String, modifier: Modifier = Modifier) {
    Text(
        text = name,
        style = MiuixTheme.textStyles.body2,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, bottom = 2.dp),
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
        modifier = modifier.fillMaxWidth().padding(start = 4.dp, top = 8.dp, bottom = 2.dp),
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
            Text(text = name, fontSize = RuleGroupTitleSize, fontWeight = FontWeight.SemiBold)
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
    /** 这条规则累计命中次数；0 表示还没命中过，干脆不显示，免得每行都挂个「0 次」。 */
    hitCount: Int = 0,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onSelectionToggle: () -> Unit = {},
    onEnabledChange: (Boolean) -> Unit,
) {
    val guideColor = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.22f)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(RowHighlightRadius))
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
                top = TocRowVerticalPadding,
                bottom = TocRowVerticalPadding,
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
                    modifier = Modifier.padding(end = 8.dp),
                )
                Text(
                    text = title,
                    fontSize = RuleTitleSize,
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
                if (hitCount > 0) {
                    Text(
                        text = stringResource(R.string.rule_hit_count, hitCount),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.7f),
                        maxLines = 1,
                        modifier = Modifier.padding(end = 12.dp),
                    )
                }
                if (trailingLabel.isNotBlank()) {
                    Text(
                        text = trailingLabel,
                        style = MiuixTheme.textStyles.body2,
                        color = if (trailingHighlight) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        modifier = Modifier.padding(end = 12.dp),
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
