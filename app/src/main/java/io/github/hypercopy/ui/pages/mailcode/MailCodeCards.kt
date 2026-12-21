package io.github.hypercopy.ui.pages.mailcode

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.mail.MailPackages
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.components.SettingsArrow
import io.github.hypercopy.ui.components.SettingsIconGap
import io.github.hypercopy.ui.components.SettingsRow
import io.github.hypercopy.ui.components.SettingsRowProgress
import io.github.hypercopy.ui.components.SettingsStatus
import io.github.hypercopy.ui.components.SwitchAction
import io.github.hypercopy.ui.framework.AppTimeText
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.StatusColors
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.Email
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.extended.Lock
import top.yukonga.miuix.kmp.icon.extended.Messages
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Scan
import top.yukonga.miuix.kmp.icon.extended.Timer
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 邮箱验证码页的各张卡。
 *
 * 页面主体只留状态与回调，卡片从这里拼：以前一个 275 行的 composable 把五张卡、三处弹窗
 * 和状态全挤在一起，改一行颜色都要滑很久。
 */

/**
 * 总开关。
 *
 * 这一页以前只有「配置齐不齐」，没有「跑不跑」：开关关着时，QQ 卡照样写着「已接入」，
 * 只有「下一轮检查」那行的小字里提一句关着，从首页提醒点进来的人根本找不到开关在哪。
 * 放最前面，一眼对上「现在到底在不在跑」。
 */
@Composable
internal fun MailSwitchCard(enabled: Boolean, onEnabledChange: (Boolean) -> Unit) {
    Card {
        SwitchAction(
            icon = MiuixIcons.Email,
            title = stringResource(R.string.settings_mail_code),
            summary = stringResource(
                if (enabled) R.string.mail_code_switch_on else R.string.mail_code_switch_off,
            ),
            checked = enabled,
            onCheckedChange = { onEnabledChange(!enabled) },
        )
    }
}

/**
 * 图片验证码识别。
 *
 * 这个开关以前夹在 QQ 邮箱那张卡的最后一行，注释还写着「图片码只走 IMAP 这条路：通知里没有
 * 图片可认」——可通知监听那条路（[io.github.hypercopy.mail.MailCodeNotificationListener] 的
 * `tryImageThenPoll`）明确会读通知里的大图去认码。只靠通知、没配 IMAP 的用户（网易、Gmail、
 * Outlook 都是这一档）要么根本找不到这个开关，要么以为它跟自己无关，通知里那张带码的图就永远
 * 认不出来。挪到页面顶层单独一张卡，位置和它管的范围一致。
 */
@Composable
internal fun MailOcrCard(enabled: Boolean, onEnabledChange: () -> Unit) {
    Card {
        SwitchAction(
            icon = MiuixIcons.Scan,
            title = stringResource(R.string.mail_code_ocr_title),
            summary = stringResource(R.string.mail_code_ocr_summary),
            checked = enabled,
            onCheckedChange = onEnabledChange,
        )
    }
}

/** QQ 邮箱：通知使用权、邮件 App 通知、地址、授权码。 */
@Composable
internal fun MailQqCard(
    connected: Boolean,
    /** 总开关。关着的时候整条链路都不跑，配置再齐也不该写「已接入」。 */
    masterEnabled: Boolean,
    notificationGranted: Boolean,
    qqMailBlocked: Boolean?,
    address: String,
    authCode: String,
    onOpenNotificationAccess: () -> Unit,
    onOpenMailAppNotifications: () -> Unit,
    onEditAddress: () -> Unit,
    onEditAuth: () -> Unit,
) {
    Card {
        // 这一行是整张卡的状态汇总，不能写死：「一条码都取不到」的时候还挂着「已接入」，
        // 下面几行却在说没授权、没填授权码，自相矛盾。总开关关着是同一个道理——
        // 配置通不通是一回事，这条链路此刻跑不跑是另一回事，页面顶上那张卡写着「已关闭」，
        // 这里再写「已接入」，用户不知道该信哪一句
        SettingsRow(
            icon = MiuixIcons.Email,
            title = stringResource(R.string.mail_code_qq_title),
            summary = stringResource(R.string.mail_code_qq_ready),
            trailing = {
                SettingsStatus(
                    text = stringResource(
                        if (!masterEnabled) R.string.mail_code_status_paused
                        else if (connected) R.string.mail_code_status_ready
                        else R.string.mail_code_status_not_set,
                    ),
                    // 绿色只留给「配通了并且在跑」：暂停时配置再齐也不是当前状态
                    color = if (masterEnabled && connected) {
                        StatusColors.SuccessText
                    } else {
                        StatusColors.WarningText
                    },
                )
            },
        )
        SettingsActionWithArrow(
            icon = MiuixIcons.Lock,
            title = stringResource(R.string.mail_code_notify_access),
            summary = stringResource(
                if (notificationGranted) R.string.mail_code_notify_access_granted
                else R.string.mail_code_notify_access_missing,
            ),
            onClick = onOpenNotificationAccess,
        )
        // 邮件 App 自己的通知才是主通道：它关着，通知监听一条都收不到
        SettingsActionWithArrow(
            icon = MiuixIcons.Messages,
            title = stringResource(R.string.mail_code_qq_app_notify),
            summary = when (qqMailBlocked) {
                null -> stringResource(R.string.mail_code_qq_app_notify_missing)
                true -> stringResource(R.string.mail_code_qq_app_notify_blocked)
                false -> stringResource(R.string.mail_code_qq_app_notify_ok)
            },
            onClick = onOpenMailAppNotifications,
        )
        SettingsActionWithArrow(
            icon = MiuixIcons.Edit,
            title = stringResource(R.string.mail_code_address),
            summary = address.ifBlank { stringResource(R.string.mail_code_address_missing) },
            onClick = onEditAddress,
        )
        SettingsActionWithArrow(
            icon = MiuixIcons.Copy,
            title = stringResource(R.string.mail_code_auth),
            summary = if (authCode.isBlank()) {
                stringResource(R.string.mail_code_auth_missing)
            } else {
                // 只露末四位：授权码等同于密码，整串摆在设置页上没有任何好处
                stringResource(R.string.mail_code_auth_filled, authCode.takeLast(4))
            },
            onClick = onEditAuth,
        )
    }
}

/** 取码进度：上次轮询时间、状态、手动查一次。 */
@Composable
internal fun MailProgressCard(
    statusText: String,
    statusReady: Boolean,
    statusAt: Long,
    lastPollAt: Long,
    /** 下一轮定时检查的预计时刻；关着 / 没配齐 / 还没跑过的情形由调用方换成一句说明。 */
    nextPollText: String,
    checking: Boolean,
    /** 「立即检查」没跑起来的原因；空着就退回到那句说明。 */
    noteRes: Int?,
    onCheckNow: () -> Unit,
) {
    Card {
        SettingsRow(
            icon = MiuixIcons.Refresh,
            title = stringResource(R.string.mail_code_progress_last),
            summary = if (lastPollAt > 0L) {
                AppTimeText.dateTime(lastPollAt)
            } else {
                stringResource(R.string.mail_code_progress_never)
            },
            trailing = {
                SettingsStatus(
                    text = statusText,
                    color = if (statusReady) StatusColors.SuccessText else StatusColors.WarningText,
                )
            },
        )
        if (statusAt > 0L && !statusReady) {
            // 上面那行的尾部已经写着结论了，这里再把它抄一遍标题就是同一句话说两遍；
            // 这一行只交代「结论是什么时候下的」。它是上一行的续行，配图标会和上一行抢意思，
            // 所以只借图标槽占位，让标题跟上面几行落在同一列
            SettingsRow(
                leading = { SettingsIconGap() },
                title = stringResource(R.string.mail_code_progress_status_at),
                summary = AppTimeText.dateTime(statusAt),
            )
        }
        SettingsRow(
            icon = MiuixIcons.Timer,
            title = stringResource(R.string.mail_code_next_poll),
            summary = nextPollText,
        )
        // 跑起来之后的画法和云规则页的下载行一致：尾部换成一枚 20dp 小转圈、行不再可点。
        // 以前只把副标题改成「正在检查…」、箭头照旧亮着也还能点，点下去没反应像按钮坏了。
        SettingsRow(
            icon = MiuixIcons.Refresh,
            title = stringResource(R.string.mail_code_check_now),
            summary = when {
                checking -> stringResource(R.string.mail_code_check_running)
                noteRes != null -> stringResource(noteRes)
                // 以前这里借的是页脚那整段说明：同一屏上同一段话说两遍，而且这行的副标题
                // 该讲「点下去做什么」，不是讲整条链路怎么工作
                else -> stringResource(R.string.mail_code_check_summary)
            },
            onClick = if (checking) null else onCheckNow,
            trailing = { if (checking) SettingsRowProgress() else SettingsArrow() },
        )
    }
}

/**
 * 其余邮箱走同一条通知监听，只是没有 IMAP 授权码这条路。
 *
 * 这三家本来就在 [MailPackages.BUILT_IN] 里，通知监听一开就能取到码；以前三行都写「待开发」，
 * 和紧下面那张卡（内置名单里明写着它们）自相矛盾。
 *
 * 三行摘要还要看通知使用权：没给的时候监听根本收不到任何通知，这三家一条码也取不到，
 * 此时还写「走同一条通知监听」就是在说一件当下不成立的事。
 */
@Composable
internal fun MailOthersCard(notificationGranted: Boolean) {
    Card {
        listOf(
            R.string.mail_code_net_ease,
            R.string.mail_code_gmail,
            R.string.mail_code_outlook,
        ).forEach { titleRes ->
            SettingsRow(
                title = stringResource(titleRes),
                summary = stringResource(
                    if (notificationGranted) R.string.mail_code_others_summary
                    else R.string.mail_code_others_summary_no_access,
                ),
            )
        }
    }
}

/** 内置名单兜不住小众客户端，留一个自己能加包的入口，省得等版本更新。 */
@Composable
internal fun MailClientsCard(extraPackages: String, onEditPackages: () -> Unit) {
    Card {
        SettingsActionWithArrow(
            icon = MiuixIcons.Messages,
            title = stringResource(R.string.mail_extra_packages_title),
            summary = if (extraPackages.isBlank()) {
                stringResource(R.string.mail_extra_packages_summary_empty)
            } else {
                stringResource(
                    R.string.mail_extra_packages_summary_filled,
                    MailPackages.parse(extraPackages).size,
                )
            },
            onClick = onEditPackages,
        )
        SettingsRow(
            icon = MiuixIcons.ListView,
            title = stringResource(R.string.mail_clients_builtin_title),
            summary = stringResource(R.string.mail_clients_builtin_summary),
        )
    }
}

/** 页脚说明：讲清「只在这个路径下才收得到码」。 */
@Composable
internal fun MailFootnote() {
    Text(
        text = stringResource(R.string.mail_code_footnote),
        style = MiuixTheme.textStyles.footnote1,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        modifier = Modifier.fillMaxWidth().padding(top = SpacingMd),
    )
}