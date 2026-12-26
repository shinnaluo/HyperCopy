package io.github.hypercopy.ui.pages.jump

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.pageContentPadding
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
    bottomContentPadding: Dp = PageBottomInset,
) {
    if (choices.isEmpty()) {
        EmptyPage(
            title = stringResource(R.string.jump_choice_empty),
            summary = stringResource(R.string.jump_choice_empty_summary),
            modifier = modifier.padding(top = topContentPadding, bottom = bottomContentPadding),
        )
        return
    }

    val sections = splitJumpChoices(choices)
    // 页尾那句指路要跟着这一页实际有什么走：只有应用候选时说「固定应用去改规则优先级」，
    // 补出了分身行才多提一句用户。以前只有一句「想固定用哪个，去规则里调优先级」，
    // 可分身那几行是系统用户、不是规则，用户照着这句话去规则里翻，翻不到任何「用哪个用户」。
    val hintRes = if (sections.users.isEmpty()) {
        R.string.jump_choice_hint
    } else {
        R.string.jump_choice_hint_users
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = pageContentPadding(top = topContentPadding, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(SpacingMd),
    ) {
        // 两段分开摆：上面那段是「这次命中了几条规则」，按优先级排；下面那段不是规则，
        // 是同一个 App 装在几个用户里（主用户 / 分身）。以前两者塞在同一张卡里，
        // 卡头写着「命中的规则，按优先级排列」，分身那几行既不是规则也没有优先级，
        // 看着像是又命中了几个 App。分卡片之后，卡头的说法对每张卡都成立。
        if (sections.rules.isNotEmpty()) {
            item { GroupHeader(topPadding = 0.dp, text = stringResource(R.string.jump_choice_header)) }
            item {
                Card {
                    Column {
                        sections.rules.forEach { choice ->
                            JumpChoiceRow(
                                choice = choice,
                                // 主标题留给应用名：一排包名和规则名并列时，先认出是谁家 App 才知道要不要它
                                // 首选就是优先级最高的那条，也就是直接点岛体会走的那条
                                primary = choice.index == 0,
                                onChoice = onChoice,
                            )
                        }
                    }
                }
            }
        }
        if (sections.users.isNotEmpty()) {
            item { GroupHeader(text = stringResource(R.string.jump_choice_users_header)) }
            item {
                Card {
                    Column {
                        sections.users.forEach { choice ->
                            JumpChoiceRow(choice = choice, primary = false, onChoice = onChoice)
                        }
                    }
                }
            }
        }
        item { GroupHeader(text = stringResource(hintRes)) }
    }
}

@Composable
private fun JumpChoiceRow(
    choice: PendingJumpCoordinator.JumpChoiceInfo,
    primary: Boolean,
    onChoice: (PendingJumpCoordinator.JumpChoiceInfo) -> Unit,
) {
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

/**
 * 候选行分两段：命中规则的（`userId == null`）和同一个 App 的其它用户（`userId != null`）。
 *
 * 纯切分，顺序按原样保留：规则那段的第 0 行就是「首选」，用户那段按用户表顺序。
 */
internal data class JumpChoiceSections(
    val rules: List<PendingJumpCoordinator.JumpChoiceInfo>,
    val users: List<PendingJumpCoordinator.JumpChoiceInfo>,
)

internal fun splitJumpChoices(
    choices: List<PendingJumpCoordinator.JumpChoiceInfo>,
): JumpChoiceSections = JumpChoiceSections(
    rules = choices.filter { it.userId == null },
    users = choices.filter { it.userId != null },
)
