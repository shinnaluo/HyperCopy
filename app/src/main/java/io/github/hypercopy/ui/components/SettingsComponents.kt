package io.github.hypercopy.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hypercopy.ui.framework.CardInnerPadding
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.ArrowRight
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 全 App 唯一的设置行：左侧图标（可选）+ 标题/说明 + 尾部插槽。
 *
 * 尾部只有三种标准形态，页面里不要再手写 Row：
 * [SettingsArrow] 箭头、`Switch` 开关、[SettingsStatus] 状态文字。
 * 没有尾部就传 `trailing = null`；不可点就传 `onClick = null`。
 */
@Composable
fun SettingsRow(
    title: String,
    summary: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    leading: (@Composable () -> Unit)? = null,
    role: Role = Role.Button,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val base = modifier.fillMaxWidth()
    val rowModifier = if (onClick == null) {
        base.padding(SettingsItemMargin)
    } else {
        base.clickable(role = role, onClick = onClick).padding(SettingsItemMargin)
    }
    val hasLeading = leading != null || icon != null
    Row(modifier = rowModifier, verticalAlignment = Alignment.CenterVertically) {
        when {
            leading != null -> leading()
            icon != null -> SettingsIcon(imageVector = icon)
        }
        Column(
            modifier = if (trailing == null) {
                Modifier.padding(start = if (hasLeading) SettingsTextStartPadding else 0.dp)
            } else {
                Modifier.padding(start = if (hasLeading) SettingsTextStartPadding else 0.dp, end = 12.dp).weight(1f)
            },
        ) {
            Text(text = title, style = MiuixTheme.textStyles.headline1)
            if (summary.isNotBlank()) {
                Text(
                    text = summary,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        trailing?.invoke()
    }
}

/**
 * 分组标题的唯一实现：卡片之间那一行小标题。
 *
 * 设置页、活动记录、规则列表以前各写一份，字号和上边距各不相同；现在样式从这里出，
 * 需要更强调的页面（规则列表的组标题）自己传 [style] 和 [topPadding]，不再各写一个函数。
 * 左边缘对齐卡片，和卡片里的文字左边缘差 4dp。
 */
@Composable
fun GroupHeader(
    text: String,
    modifier: Modifier = Modifier,
    topPadding: Dp = 4.dp,
    style: TextStyle = MiuixTheme.textStyles.title3,
    color: Color = Color.Unspecified,
) {
    Text(
        text = text,
        style = style,
        color = color,
        modifier = modifier.padding(start = 4.dp, top = topPadding),
    )
}

/** 只是可点的一行，尾部什么都没有。 */
@Composable
fun SettingsAction(icon: ImageVector, title: String, summary: String, onClick: () -> Unit) {
    SettingsRow(icon = icon, title = title, summary = summary, onClick = onClick)
}

/** 可点的一行，尾部箭头。 */
@Composable
fun SettingsActionWithArrow(icon: ImageVector, title: String, summary: String, onClick: () -> Unit) {
    SettingsRow(icon = icon, title = title, summary = summary, onClick = onClick, trailing = { SettingsArrow() })
}

/** 带图标的开关行。 */
@Composable
fun SwitchAction(icon: ImageVector, title: String, summary: String, checked: Boolean, onCheckedChange: () -> Unit) {
    SettingsRow(
        icon = icon,
        title = title,
        summary = summary,
        role = Role.Switch,
        onClick = onCheckedChange,
        trailing = { Switch(checked = checked, onCheckedChange = { onCheckedChange() }) },
    )
}

/** 不带图标的开关行，给卡片内的二级开关用。 */
@Composable
fun SwitchRow(title: String, summary: String, checked: Boolean, onCheckedChange: () -> Unit) {
    SettingsRow(
        title = title,
        summary = summary,
        role = Role.Switch,
        onClick = onCheckedChange,
        trailing = { Switch(checked = checked, onCheckedChange = { onCheckedChange() }) },
    )
}

/** 尾部是状态文字的一行（权限、省电、版本号这类）。 */
@Composable
fun StatusRow(
    title: String,
    summary: String,
    statusText: String,
    statusColor: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    icon: ImageVector? = null,
    onClick: (() -> Unit)? = null,
) {
    SettingsRow(
        title = title,
        summary = summary,
        icon = icon,
        onClick = onClick,
        trailing = { SettingsStatus(text = statusText, color = statusColor) },
    )
}

/** 标准尾部的箭头。 */
@Composable
fun SettingsArrow() {
    Icon(
        imageVector = MiuixIcons.Basic.ArrowRight,
        contentDescription = null,
        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.size(18.dp),
    )
}

/** 标准尾部的状态文字。 */
@Composable
fun SettingsStatus(text: String, color: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary) {
    Text(text = text, style = MiuixTheme.textStyles.body2, color = color)
}

/** 32dp 图标槽，保证所有行的标题从同一条竖线开始。 */
@Composable
fun SettingsIcon(imageVector: ImageVector) {
    Row(modifier = Modifier.width(SettingsIconSlotWidth)) {
        Icon(
            imageVector = imageVector,
            contentDescription = null,
            tint = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.size(24.dp),
        )
    }
}

// 设置页的列表行内边距：以前这里又写死一个 14dp，和 CardInnerPadding 是同一个数值的两份定义，
// 改一处另一处就不跟了。现在直接引用 CardInnerPadding，字号/留白只有一个来源。
internal val SettingsItemMargin = PaddingValues(all = CardInnerPadding)

private val SettingsIconSlotWidth = 32.dp
private val SettingsTextStartPadding = 8.dp
