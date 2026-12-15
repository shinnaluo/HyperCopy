package io.github.hypercopy.ui.components

/**
 * 规则页里的系统链接卡片：一个总开关 + 一个 App 列表 + 空态。
 *
 * 从 RuleComponents.kt 里拆出来：那个文件原来一个 800 行，卡片、工具条、行组件全挤在一起。
 */
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.data.systemlink.SystemLinkApp
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingXs
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Switch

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
