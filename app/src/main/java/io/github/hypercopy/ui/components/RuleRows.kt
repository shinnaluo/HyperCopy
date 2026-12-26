package io.github.hypercopy.ui.components

/**
 * 规则列表的行与标题：规则卡片、分组标题、目录行、层级标题。
 *
 * 目录行（RuleTocRow）是规则页复用最多的组件：分组视图、编辑页、创建弹窗都用它，
 * 所以「停用标签」「缩进引导线」「命中次数」这些细节单独一个文件更不容易被误改。
 */
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.CapsuleShape
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.RowHighlightRadius
import io.github.hypercopy.ui.framework.RuleGroupTitleSize
import io.github.hypercopy.ui.framework.RuleTitleSize
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXxs
import io.github.hypercopy.ui.framework.TocRowVerticalPadding
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.github.hypercopy.ui.framework.IconSizeLg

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
                modifier = Modifier.padding(end = SpacingMd),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SpacingXs)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(SpacingSm),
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
                        color = if (rule.enabled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.weight(1f, fill = false),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    // 详情列表也要标停用：多选态里开关会换成勾选框，不标就完全看不出来
                    if (!rule.enabled) DisabledTag()
                    if (!badgeText.isNullOrBlank()) {
                        Text(
                            text = badgeText,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onPrimary,
                            modifier = Modifier
                                .clip(CapsuleShape)
                                .background(MiuixTheme.colorScheme.primary)
                                .padding(horizontal = SpacingSm, vertical = 1.dp),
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
                        .padding(start = SpacingMd)
                        .size(IconSizeLg)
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
                    modifier = Modifier.padding(start = SpacingMd),
                )
            }
            if (!selectionMode && !sortMode) {
                Switch(checked = rule.enabled, onCheckedChange = { onEnabledChange(!rule.enabled) })
                SmallIconButton(
                    icon = MiuixIcons.ChevronForward,
                    contentDescription = stringResource(R.string.action_edit),
                    onClick = onEditClick,
                    modifier = Modifier.padding(start = SpacingMd),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    backgroundColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.08f),
                )
            }
        }
    }
}
/**
 * 大类横向菜单栏：一、网盘类 / 二、媒体类 …，右侧带该大类的规则条数。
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
        modifier = modifier.fillMaxWidth().padding(start = SpacingXs, top = SpacingSm, bottom = SpacingXxs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!number.isNullOrBlank()) {
            Text(
                text = number,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.padding(end = SpacingSm),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            // 组标题要比规则行标题略大一号，否则两者同字号，页面看起来是一堆平铺的黑字
            Text(text = name, fontSize = RuleGroupTitleSize, fontWeight = FontWeight.SemiBold)
            // 组标题只写一句：首选 App 已经在下面第一行（编号 1）写着，再来一遍就是把同样的字印两遍。
            // 所以只有「首选那一层不止一个候选」时，标题才需要点明首选是谁；否则只报候选数。
            Text(
                text = if (effectivePackage.isBlank()) {
                    stringResource(R.string.rule_group_candidate_count, count)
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
                    .clip(CapsuleShape)
                    // 中性胶囊：这一行已经有一个标题和一串包名，再放一块蓝底按钮会抢走全部注意力
                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                    .clickable(onClick = onChangeAppClick)
                    .padding(horizontal = SpacingMd, vertical = 6.dp),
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
 * 目录行左缩进：基准 + 每级步进。
 *
 * 层级本身已经由「第 N 优先级」小标题和那根引导线交代清楚，缩进只是辅助，所以每级的步进
 * 只需要「看得出来是下一级」，不该再吃掉标题的宽度。原来每级 26dp，三级 = base + 78dp；
 * 而这个缩进目前只有优先级弹窗在传非 0 值，那个弹窗的内容区在 360dp 屏上约 284dp，
 * 减掉 78dp 缩进、右侧「设为第一」标注（约 56dp）和行尾开关（约 52dp），标题只剩三四个字。
 * 收到 16dp（三级合计 52dp）——层级照旧看得清，标题能多留两个字。
 */
private const val TocRowBaseIndent = 4
private const val TocRowIndentStep = 16

/**
 * 缩进行的引导线几何。
 *
 * 四个值必须一起动：线画在「上一级缩进起点再右移 [TocGuideInset]」，与正文之间留
 * `TocRowIndentStep - TocGuideInset` 的空隙；上下各让 [TocGuideVerticalInset]，相邻两行的
 * 线之间留出 2 倍这个值，看起来才是一段一段挂在父级下面，而不是一根连到底的通栏竖线。
 */
private val TocGuideInset = 5.dp
private val TocGuideWidth = 2.dp
private val TocGuideCorner = 1.dp
private val TocGuideVerticalInset = 8.dp

/**
 * 书籍目录页式的一条：编号 + 名称 + 右侧标注。
 * 组内优先级的层级靠左侧缩进和「第 N 优先级」小标题区分，同层多条 = 同层候选 App。
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun RuleTocRow(
    numberLabel: String,
    title: String,
    supporting: String,
    trailingLabel: String,
    trailingHighlight: Boolean,
    enabled: Boolean,
    /**
     * 多选态下合并行只有一部分规则被勾上。
     *
     * 行底色按「任一条选中」铺，视觉上和整组选中一样；不额外标注，用户点下去期待的是取消，
     * 实际走的是「补齐整组」，所以这枚标签和多选态同生共死。
     */
    partiallySelected: Boolean = false,
    /**
     * 合并行里只停用了一部分规则。
     *
     * 这类行原来完全没有标记：`enabled` 取的是「任一条启用」，只有全部停用才挂「已停用」标签，
     * 于是「同 App 三条规则、其中两条早被停用」在列表上和全开一模一样，用户得展开才看得出来。
     */
    partiallyDisabled: Boolean = false,
    tierIndent: Int,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    selectionMode: Boolean = false,
    /**
     * 选中底色的上下两个圆角。
     *
     * 默认两头都是圆的（单独一条选中时就是一张胶囊卡片）。但分组视图里「一个 App + 它展开的
     * 几条规则」常常整段一起被选中，几条连续的行各自带满圆角，接缝处就会挤出一排小凹口，
     * 看上去像一条被咬过的色带。所以调用方按「上一条 / 下一条是否也选中」把中间的角削平，
     * 整段连续选中就画成一个圆角矩形。
     */
    selectedTopRounded: Boolean = true,
    selectedBottomRounded: Boolean = true,
    expandable: Boolean = false,
    expanded: Boolean = false,
    /**
     * 点展开箭头时做什么。
     *
     * 多选态里整行的点击已经被「勾选 / 取消」占用了（见 [combinedClickable] 那一段），
     * 合并行原来只能靠点整行展开，于是多选态下这个 ▸ 变成看得见、点不动的死箭头——
     * 用户想确认「这一行到底合并了哪几条规则再决定要不要勾」时没有入口。
     * 箭头自己带一个点击区，两种模式下都能展开。
     */
    onExpandToggle: (() -> Unit)? = null,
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
            .clip(
                if (selected) {
                    RoundedCornerShape(
                        topStart = if (selectedTopRounded) RowHighlightRadius else 0.dp,
                        topEnd = if (selectedTopRounded) RowHighlightRadius else 0.dp,
                        bottomEnd = if (selectedBottomRounded) RowHighlightRadius else 0.dp,
                        bottomStart = if (selectedBottomRounded) RowHighlightRadius else 0.dp,
                    )
                } else {
                    RoundedCornerShape(0.dp)
                },
            )
            // 分组视图里选中后必须有底色，否则长按选了哪一条完全看不出来
            .background(if (selected) MiuixTheme.colorScheme.primary.copy(alpha = 0.14f) else Color.Transparent)
            // 缩进的行在左侧补一条引导线，层级是「挂在上一条下面」而不是凭空右移
            .drawBehind {
                if (tierIndent <= 0) return@drawBehind
                val lineX = (TocRowBaseIndent + (tierIndent - 1) * TocRowIndentStep).dp.toPx() + TocGuideInset.toPx()
                val inset = TocGuideVerticalInset.toPx()
                drawRoundRect(
                    color = guideColor,
                    topLeft = Offset(lineX, inset),
                    size = Size(TocGuideWidth.toPx(), size.height - inset * 2),
                    cornerRadius = CornerRadius(TocGuideCorner.toPx()),
                )
            }
            .combinedClickable(
                onClick = { if (selectionMode) onSelectionToggle() else onClick() },
                onLongClick = onLongClick,
            )
            .padding(
                start = (TocRowBaseIndent + tierIndent * TocRowIndentStep).dp,
                end = SpacingXs,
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
                    modifier = Modifier.padding(end = SpacingSm),
                )
                val hasTrailingLabel = trailingLabel.isNotBlank()
                // 标题 + 状态标签一起吃掉「编号之后、右侧标签之前」的全部宽度。
                // 以前标题宽度有两套互斥算法：没标签时 weight 不填充，有标签时套一个写死的
                // 180dp 上限再拿 Spacer 顶开——上限和真实可用宽度无关，折叠屏展开（580dp）
                // 或有标签的行只要名字长一点，就会被截在 180dp，右边还空着一大片。
                // 现在只有一套：这段整体 weight(1f) 占满剩余，标题在里面 weight 不填充——
                // 名字短就紧跟标签，名字长就按这一行真正的可用宽度截断，标签永远贴右。
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        fontSize = RuleTitleSize,
                        fontWeight = FontWeight.Medium,
                        color = if (enabled) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    // 停用状态原来只靠文字变淡和右侧开关的关态，一进多选态开关换成勾选框就彻底看不出来了，
                    // 这里补一枚小标签，两种状态都一直显示
                    if (!enabled) {
                        DisabledTag()
                    } else if (partiallyDisabled) {
                        PartialDisabledTag()
                    }
                    if (selectionMode && partiallySelected) {
                        PartialSelectedTag()
                    }
                    // 合并行（同一个 App 多条规则）右侧给个展开箭头，提示点一下能看到全部
                    if (expandable) {
                        val arrow = if (expanded) "▾" else "▸"
                        val arrowColor = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        if (onExpandToggle != null) {
                            // 箭头自带点击区：多选态下整行去勾选了，这里仍要能展开看子规则
                            Text(
                                text = arrow,
                                style = MiuixTheme.textStyles.body2,
                                color = arrowColor,
                                modifier = Modifier
                                    .padding(start = SpacingXs)
                                    .clickable(onClick = onExpandToggle),
                            )
                        } else {
                            Text(
                                text = arrow,
                                style = MiuixTheme.textStyles.body2,
                                color = arrowColor,
                                modifier = Modifier.padding(start = SpacingXs),
                            )
                        }
                    }
                }
                // 原来是目录页那种点线，列表一长满屏都是小圆点；直接把剩余宽度留成空白更干净。
                // 标签是上面那段 weight 的兄弟节点：上面占满了剩余宽度，它自然落在最右边
                if (hasTrailingLabel) {
                    Text(
                        text = trailingLabel,
                        style = MiuixTheme.textStyles.body2,
                        color = if (trailingHighlight) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                        modifier = Modifier.padding(start = SpacingXs, end = SpacingMd),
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
        // 命中次数跟开关同一条水平线：放在内层标题行里会顶到第一行文本的高度，
        // 两行内容的行一眼就能看出它比开关高一截
        if (!selectionMode && hitCount > 0) {
            Text(
                text = stringResource(R.string.rule_hit_count, hitCount),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.7f),
                maxLines = 1,
                modifier = Modifier.padding(start = SpacingSm),
            )
        }
        if (selectionMode) {
            Checkbox(
                state = if (selected) ToggleableState.On else ToggleableState.Off,
                onClick = onSelectionToggle,
                modifier = Modifier.padding(start = SpacingSm),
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
        modifier = modifier.fillMaxWidth().padding(start = SpacingXs, top = SpacingMd, bottom = SpacingXxs),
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

/**
 * 合并行里「部分选中」的标记。
 *
 * 合并行只要有一条被勾上就整行高亮，看着像「整组已选」，但点一下是按「补齐整组」处理的
 * （见 toggleSelection：全选才整组取消）。这两种状态外观一致、点击结果相反，
 * 多选态里必须把这枚标签挂出来，否则用户以为点一下会取消，实际是又多选了一条。
 */
@Composable
internal fun PartialSelectedTag(modifier: Modifier = Modifier) {
    RowStateTag(
        text = stringResource(R.string.rule_tag_partial_selected),
        modifier = modifier,
    )
}

/** 合并行里「部分停用」的标记：不是全停，所以不能写「已停用」，但也不能什么都不显示。 */
@Composable
internal fun PartialDisabledTag(modifier: Modifier = Modifier) {
    RowStateTag(
        text = stringResource(R.string.rule_tag_partial_disabled),
        modifier = modifier,
    )
}

/**
 * 「已停用」小标签。
 *
 * 规则页的两套行（详情卡片 RuleCard / 分组视图 RuleTocRow）都得挂这一枚：
 * 多选态和排序态下开关被勾选框、拖拽把手顶掉，只看文字颜色分不清哪条停用了。
 */
@Composable
internal fun DisabledTag(modifier: Modifier = Modifier) {
    RowStateTag(
        text = stringResource(R.string.rule_filter_disabled),
        modifier = modifier,
    )
}
