package io.github.hypercopy.ui.pages.rules

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.ui.components.SettingsRow
import io.github.hypercopy.ui.components.SmallIconButton
import io.github.hypercopy.ui.framework.ChipCornerRadius
import io.github.hypercopy.ui.framework.ChipHeight
import io.github.hypercopy.ui.framework.ChipLabelSize
import io.github.hypercopy.ui.framework.IconSizeSm
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingXxs
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Check
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 顶部两个筛选器各自展开的那张小卡片。
 *
 * 以前分类和快筛是两排横向滚动的胶囊：分类一多，「购物类」被挤出屏幕外；两排加起来占掉
 * 首屏三十多 dp，真正要看的是下面的规则。现在收成「分类：网盘类 ▾」「状态：全部 ▾」两个
 * 选择器，点谁就在这一行下面展开一张卡片列选项，选完自动收起。
 */
internal enum class RuleFilterPanel { None, Category, Status }

/** 分类选择器里两个固定项：系统分区与云规则商店，其余选项都是用户分组。 */
internal const val CategoryOptionSystem = "system"
internal const val CategoryOptionCloud = "cloud"

/** 展开卡片的最高高度：再高就把下面的规则列表整块顶出屏幕了。 */
private val RuleFilterPanelMaxHeight = 320.dp

/** 展开卡片里的一行：分类或快筛，带条数和选中标记。 */
internal data class RuleFilterOption(
    val key: String,
    val label: String,
    val count: Int? = null,
    val selected: Boolean = false,
)

@Composable
internal fun RuleFilterBar(
    categoryValue: String,
    statusValue: String,
    showStatus: Boolean,
    expandedPanel: RuleFilterPanel,
    onTogglePanel: (RuleFilterPanel) -> Unit,
    onManageGroups: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(SpacingSm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilterSelectChip(
            label = stringResource(R.string.rule_filter_category),
            value = categoryValue,
            expanded = expandedPanel == RuleFilterPanel.Category,
            onClick = { onTogglePanel(RuleFilterPanel.Category) },
            modifier = Modifier.weight(if (showStatus) 1f else 1.6f),
        )
        if (showStatus) {
            FilterSelectChip(
                label = stringResource(R.string.rule_filter_status),
                value = statusValue,
                expanded = expandedPanel == RuleFilterPanel.Status,
                onClick = { onTogglePanel(RuleFilterPanel.Status) },
                modifier = Modifier.weight(1f),
            )
        }
        // 分组改名/排序以前挂在分类胶囊行的末尾，收成选择器之后这一格还在原位
        if (onManageGroups != null) {
            SmallIconButton(
                icon = MiuixIcons.Edit,
                contentDescription = stringResource(R.string.rule_group_manage_title),
                onClick = onManageGroups,
            )
        }
    }
}

/**
 * 「分类：网盘类 ▾」这样的选择器。展开时箭头朝上，颜色也跟着变深，和选中胶囊同一套语言。
 *
 * [spread] 管宽的时候箭头贴哪：两个并排的选择器（规则页）文字后面紧接箭头就够，[spread] 关着；
 * 拉到整行宽的时候（设置页的分段）箭头要顶到右端，否则右边空一大片、箭头孤零零杵在文字后面。
 */
@Composable
internal fun FilterSelectChip(
    label: String,
    value: String,
    expanded: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    spread: Boolean = false,
) {
    Row(
        modifier = modifier
            .height(ChipHeight)
            .clip(RoundedCornerShape(ChipCornerRadius))
            .background(
                if (expanded) {
                    MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                } else {
                    MiuixTheme.colorScheme.surfaceContainerHigh
                },
            )
            .clickable(onClick = onClick)
            .padding(horizontal = SpacingMd),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(SpacingXxs),
    ) {
        Text(
            // 冒号跟着语言走：英文界面以前是这个样子硬拼中文全角冒号「Category：All」
            text = stringResource(R.string.rule_filter_chip_value, label, value),
            fontSize = ChipLabelSize,
            fontWeight = if (expanded) FontWeight.Medium else FontWeight.Normal,
            color = if (expanded) {
                MiuixTheme.colorScheme.onSurface
            } else {
                MiuixTheme.colorScheme.onSurfaceVariantSummary
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = spread),
        )
        Icon(
            imageVector = MiuixIcons.ChevronForward,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            modifier = Modifier
                .size(IconSizeSm)
                .rotate(if (expanded) -90f else 90f),
        )
    }
}

/**
 * 展开后的选项卡：一张普通 [Card]，和列表里的规则卡同一种圆角与底色。
 *
 * 不带标题、不带「完成」按钮：点一行就选走并收起，少一次确认。
 */
@Composable
internal fun RuleFilterPanelCard(
    options: List<RuleFilterOption>,
    onSelect: (RuleFilterOption) -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(modifier = modifier.fillMaxWidth()) {
        // 分类攒到十几个时，一张不设上限的卡片会把下面的规则列表整块顶出屏幕；
        // 这张卡又不在 LazyColumn 里、自己不会跟着滚，所以这里限高并让卡片内部滚动
        Column(
            modifier = Modifier
                .heightIn(max = RuleFilterPanelMaxHeight)
                .verticalScroll(rememberScrollState()),
        ) {
            options.forEach { option ->
                SettingsRow(
                    title = if (option.count == null) option.label else "${option.label} · ${option.count}",
                    summary = "",
                    onClick = { onSelect(option) },
                    trailing = if (option.selected) {
                        {
                            Icon(
                                imageVector = MiuixIcons.Basic.Check,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.primary,
                                modifier = Modifier.size(IconSizeSm),
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        }
    }
}
