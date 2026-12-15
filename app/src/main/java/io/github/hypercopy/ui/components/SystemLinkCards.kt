package io.github.hypercopy.ui.components

/**
 * 规则页里的系统链接卡片：一个总开关 + 一个 App 列表 + 空态。
 *
 * 从 RuleComponents.kt 里拆出来：那个文件原来一个 800 行，卡片、工具条、行组件全挤在一起。
 */
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.systemlink.SystemLinkApp
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.CapsuleShape
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.ChipCornerRadius
import io.github.hypercopy.ui.framework.ChipHeight
import io.github.hypercopy.ui.framework.ChipLabelSize
import io.github.hypercopy.ui.framework.RowHighlightRadius
import io.github.hypercopy.ui.framework.RuleGroupTitleSize
import io.github.hypercopy.ui.framework.RuleTitleSize
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXxs
import io.github.hypercopy.ui.framework.TocRowVerticalPadding
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Close
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.Forward
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.extended.SelectAll
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import io.github.hypercopy.ui.framework.IconSizeLg

@Composable
internal fun SystemLinkHandlingCard(
    checked: Boolean,
    clearClipboardAfterJump: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    onClearClipboardAfterJumpChange: (Boolean) -> Unit,
) {
    Card {
        Column(modifier = Modifier.fillMaxWidth().padding(vertical = SpacingXs)) {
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
            leading = { PackageIcon(packageName = app.packageName, modifier = Modifier.padding(end = SpacingMd)) },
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
