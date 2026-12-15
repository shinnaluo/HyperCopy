package io.github.hypercopy.ui.pages.jump

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.jump.PendingJumpCoordinator
import io.github.hypercopy.ui.components.EmptyPage
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.components.PackageIcon
import io.github.hypercopy.ui.components.SettingsArrow
import io.github.hypercopy.ui.components.SettingsRow
import io.github.hypercopy.ui.framework.AppIconSize
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import top.yukonga.miuix.kmp.basic.Card
import androidx.compose.ui.unit.dp

/**
 * 换一个跳转目标。
 *
 * 岛上一共只有两个按钮的位置，第三条候选放不下；这个页面就是那些放不下的地方，
 * 顺带让「这次想换个 App 打开」变成点一下的事，而不用先去改规则的优先级。
 * 候选是这次复制那一刻算出来的快照，过期后页面会显示成空列表，不会再拿旧链接乱跳。
 */
@Composable
fun JumpChoicePage(
    choices: List<PendingJumpCoordinator.JumpChoiceInfo>,
    onChoice: (PendingJumpCoordinator.JumpChoiceInfo) -> Unit,
    modifier: Modifier = Modifier,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = 16.dp,
) {
    if (choices.isEmpty()) {
        EmptyPage(
            title = stringResource(R.string.jump_choice_empty),
            summary = stringResource(R.string.jump_choice_empty_summary),
            modifier = modifier.padding(top = topContentPadding, bottom = bottomContentPadding),
        )
        return
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = PagePadding,
            top = topContentPadding,
            end = PagePadding,
            bottom = bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(SpacingMd),
    ) {
        item { GroupHeader(topPadding = 0.dp, text = stringResource(R.string.jump_choice_header)) }
        item {
            Card {
                Column {
                    choices.forEach { choice ->
                        val primary = choice.userId == null && choice.index == 0
                        SettingsRow(
                            // 主标题留给应用名：一排包名和规则名并列时，先认出是谁家 App 才知道要不要它
                            title = choice.appLabel.ifBlank { choice.packageName },
                            // 副标题写规则名 + 包名：同名规则（比如网盘和网盘里的「云取」）只有这一行能区分开；
                            // 分身行的规则名位置换成了「主用户 / 分身名」，一眼能看出这一行是切用户不是切目标
                            summary = buildString {
                                if (choice.title.isNotBlank()) append(choice.title).append(" · ")
                                append(choice.packageName)
                                if (primary) append(" · ").append(stringResource(R.string.rule_priority_current))
                            },
                            leading = {
                                PackageIcon(
                                    packageName = choice.packageName,
                                    modifier = Modifier.padding(end = SpacingMd).size(AppIconSize),
                                )
                            },
                            onClick = { onChoice(choice) },
                            trailing = { SettingsArrow() },
                        )
                    }
                }
            }
        }
        item { GroupHeader(text = stringResource(R.string.jump_choice_hint)) }
    }
}
