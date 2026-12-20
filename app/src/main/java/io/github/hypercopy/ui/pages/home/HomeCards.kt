package io.github.hypercopy.ui.pages.home

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.mail.MailCodeAccess
import io.github.hypercopy.Config
import io.github.hypercopy.R
import io.github.hypercopy.ui.components.MonitorModeOption
import io.github.hypercopy.ui.components.SettingsRow
import io.github.hypercopy.ui.components.SmallIconButton
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.ClipboardMonitorMode
import io.github.hypercopy.ui.framework.ListRowVerticalPadding
import io.github.hypercopy.ui.framework.openAppDetails
import io.github.hypercopy.ui.framework.openBatterySettings
import io.github.hypercopy.ui.framework.openLsposedManager
import io.github.hypercopy.ui.framework.openNotificationSettings
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.SpacingXxs
import io.github.hypercopy.ui.framework.StatCardHeight
import io.github.hypercopy.ui.framework.StatusColors
import io.github.hypercopy.ui.framework.StatusWatermarkOffsetX
import io.github.hypercopy.ui.framework.StatusWatermarkOffsetY
import io.github.hypercopy.ui.framework.StatusWatermarkSize
import io.github.hypercopy.ui.framework.WideLayoutBreakpoint
import io.github.hypercopy.ui.pages.settings.jumpNotificationModeLabel
import io.github.hypercopy.ui.activities.MailCodeActivity
import io.github.libxposed.service.XposedService
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.extended.ChevronForward
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.unit.dp

/**
 * 首页那几张卡：整体状态、监听方式、权限要求、两个数字格。
 *
 * 页面本身只负责「读状态 → 排卡片顺序」；这些卡片各写各的，原来和页面挤在同一个
 * 文件里（742 行），页面真正的逻辑其实不到两百行。
 */
@Composable
internal fun StatusCard(
    active: Boolean,
    moduleConnected: Boolean,
    batteryUnrestricted: Boolean,
    workMode: String,
    enabledRuleCount: Int,
) {
    // 三张卡各定义一次，宽屏/窄屏只决定怎么排。
    //
    // 以前两个分支把三张卡的参数各抄一遍：`active` / `moduleConnected` / `batteryUnrestricted`
    // 各出现两次、两段文案各出现两次、行高在六处调用点各传一遍。给状态卡加一个参数
    // 就得记着改两处，漏一处的结果是同一个首页在平板和手机上长得不一样 —— 这种差异不会报错，
    // 只会等用户来截图。
    val statusCard: @Composable (Modifier) -> Unit = { cardModifier ->
        MainStatusCard(
            active = active,
            moduleConnected = moduleConnected,
            batteryUnrestricted = batteryUnrestricted,
            modifier = cardModifier,
        )
    }
    val workModeCard: @Composable (Modifier) -> Unit = { cardModifier ->
        StatCard(
            title = stringResource(R.string.home_work_mode),
            content = workModeLabel(workMode),
            modifier = cardModifier,
        )
    }
    val ruleCountCard: @Composable (Modifier) -> Unit = { cardModifier ->
        StatCard(
            title = stringResource(R.string.home_rule_count),
            content = stringResource(R.string.home_enabled_rule_count, enabledRuleCount),
            modifier = cardModifier,
        )
    }
    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        if (maxWidth >= WideLayoutBreakpoint) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(SpacingMd),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                statusCard(Modifier.weight(1f))
                workModeCard(Modifier.weight(1f))
                ruleCountCard(Modifier.weight(1f))
            }
        } else {
            // 窄屏以前是「左边一张正方形状态卡、右边两张各占一半」：正方形意味着卡片高度由屏幕宽度
            // 决定，折叠屏展开到 580dp 时状态卡会长到 270dp 高，里面只有两行字；字号放大时右边那两张
            // 各只有一半高度，反而装不下。现在三张卡都用同一个 StatCardHeight，状态卡独占一行，
            // 两张数字格并排放在下面 —— 高度和宽屏一致，不再跟着宽度走。
            Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpacingMd)) {
                statusCard(Modifier.fillMaxWidth())
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(SpacingMd),
                ) {
                    workModeCard(Modifier.weight(1f))
                    ruleCountCard(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
internal fun MainStatusCard(
    active: Boolean,
    moduleConnected: Boolean,
    batteryUnrestricted: Boolean,
    modifier: Modifier = Modifier,
) {
    val warning = active && !batteryUnrestricted
    val dark = isSystemInDarkTheme()
    val statusColor = when {
        warning -> StatusColors.Warning
        active -> StatusColors.Success
        else -> StatusColors.Danger
    }
    // 底色直接由状态色降透明度得到：浅色下是淡彩底，深色下自动变成暗底上的微光，两边都不刺眼
    val statusBackground = statusColor.copy(alpha = if (dark) 0.20f else 0.12f)
    // 标题和副标题都走 colorScheme：以前这里写死 #101010 / #2F3A32，主题换了底色不跟着变
    val titleColor = MiuixTheme.colorScheme.onSurface
    // 深色下的警告色已经由 StatusColors 换成 #FFB340，这里不再单独兜底
    val subtitleColor = if (warning) StatusColors.Warning else MiuixTheme.colorScheme.onSurfaceVariantSummary

    // 行高由卡片自己带：这张卡出现的每个地方都是 StatCardHeight，让调用方各传一遍只会漏
    Card(
        modifier = modifier.height(StatCardHeight),
        colors = CardDefaults.defaultColors(color = statusBackground),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 直接锚右下角再推出去，省掉中间那层「填满父容器再对齐」的 Box：
            // 原来那一层的唯一作用就是把 offset 和 bottomEnd 拆成两处写，读起来像是
            // 先铺满再整体平移，实际上等价于「图标右下角 = 卡片右下角 + 偏移」。
            //
            // 高度显式写成卡片行高：以前只给一个 136dp 的方形尺寸，靠父约束把 136 夹成 112，
            // 读代码只看到「要一个 136 的图标」，看不出「纵向刚好铺满卡片高」是有意的，
            // 换个人把 136 调成 200 就会莫名变高。宽度仍留上限、由父约束收窄，
            // 这样窄卡（宽屏三卡并排时更窄）不会溢出。
            Icon(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(StatusWatermarkOffsetX, StatusWatermarkOffsetY)
                    .size(width = StatusWatermarkSize, height = StatCardHeight),
                imageVector = MiuixIcons.Copy,
                contentDescription = null,
                tint = statusColor.copy(alpha = 0.78f),
            )
            Column(modifier = Modifier.fillMaxSize().padding(CardInnerPadding)) {
                Text(
                    text = stringResource(if (active) R.string.status_working else R.string.status_not_active),
                    style = MiuixTheme.textStyles.title1,
                    color = titleColor,
                )
                Text(
                    text = stringResource(
                        statusSubtitleRes(active, moduleConnected, batteryUnrestricted),
                    ),
                    style = MiuixTheme.textStyles.body2,
                    color = subtitleColor,
                    modifier = Modifier.padding(top = SpacingXxs),
                )
            }
        }
    }
}

@Composable
internal fun MonitorModeCard(
    options: List<MonitorModeOption>,
    selectedMode: ClipboardMonitorMode,
    permissionGranted: Boolean,
    batteryUnrestricted: Boolean,
    onModeChange: (ClipboardMonitorMode) -> Unit,
    onRequestPermission: () -> Unit,
    onOpenBatterySettings: () -> Unit,
) {
    val showPermissionStatus = selectedMode == ClipboardMonitorMode.Shizuku || !permissionGranted
    val showStatusRows = showPermissionStatus || !batteryUnrestricted

    Card {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = if (showStatusRows) 14.dp else 0.dp)) {
            OverlayDropdownPreference(
                title = stringResource(R.string.clipboard_monitor_mode),
                summary = stringResource(R.string.clipboard_monitor_mode_summary),
                items = options.map { it.label },
                selectedIndex = options.indexOfFirst { it.value == selectedMode }.coerceAtLeast(0),
                insideMargin = PaddingValues(horizontal = CardInnerPadding, vertical = CardInnerPadding),
                onSelectedIndexChange = { onModeChange(options[it].value) },
            )
            if (showPermissionStatus) {
                StatusActionRow(
                    title = stringResource(if (selectedMode == ClipboardMonitorMode.Shizuku) R.string.permission_shizuku_status else R.string.permission_root_status),
                    content = stringResource(if (permissionGranted) R.string.permission_granted else R.string.permission_missing),
                    showAction = !permissionGranted,
                    actionContentDescription = stringResource(R.string.action_request_permission),
                    onActionClick = onRequestPermission,
                )
            }
            if (!batteryUnrestricted) {
                StatusActionRow(
                    title = stringResource(R.string.battery_status),
                    content = stringResource(R.string.status_battery_abnormal),
                    showAction = true,
                    actionContentDescription = stringResource(R.string.action_battery_settings),
                    onActionClick = onOpenBatterySettings,
                )
            }
        }
    }
}


@Composable
internal fun StatusActionRow(
    title: String,
    content: String,
    showAction: Boolean,
    actionContentDescription: String,
    onActionClick: () -> Unit,
) {
    // 也用 SettingsRow：以前这里手写 18dp 横距 + 5dp 竖距，文字比同卡片里的其它行右移 4dp
    SettingsRow(
        title = title,
        summary = content,
        onClick = if (showAction) onActionClick else null,
        trailing = if (!showAction) {
            null
        } else {
            {
                // 尺寸不再手写：全 App 的小图标按钮只有 SmallIconButton 这一种规格
                SmallIconButton(
                    icon = MiuixIcons.ChevronForward,
                    contentDescription = actionContentDescription,
                    onClick = onActionClick,
                    modifier = Modifier.padding(start = SpacingMd),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    backgroundColor = MiuixTheme.colorScheme.primary.copy(alpha = 0.08f),
                )
            }
        },
    )
}

@Composable
internal fun StatCard(title: String, content: String, modifier: Modifier = Modifier) {
    // 同上：行高是这张卡的属性，不是调用方的事
    Card(modifier = modifier.fillMaxWidth().height(StatCardHeight)) {
        Column(
            modifier = Modifier.fillMaxSize().padding(CardInnerPadding),
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = content,
                style = MiuixTheme.textStyles.headline1,
                color = MiuixTheme.colorScheme.onSurface,
                modifier = Modifier.padding(top = SpacingXs),
            )
        }
    }
}

@Composable
internal fun RequirementCard(
    isShizukuMode: Boolean,
    permissionGranted: Boolean,
    batteryUnrestricted: Boolean,
    notificationsEnabled: Boolean,
    /** 应用级开关开着、却有一条真会用的渠道被关掉时，这里放那条渠道的名字资源。 */
    blockedNotificationChannelName: Int?,
    xposedService: XposedService?,
    jumpNotificationMode: JumpNotificationMode,
    showQqMailNotifyReminder: Boolean,
    /** 邮箱验证码的授权码失效了：这件事原来只有通知一条路，通知被关就等于没人知道。 */
    showMailAuthReminder: Boolean,
    showSmsPermissionReminder: Boolean,
    onRequestSmsPermission: () -> Unit,
) {
    val context = LocalContext.current
    Card {
        Column(modifier = Modifier.fillMaxWidth().padding(CardInnerPadding)) {
            // 模块这一行两种模式都要有：Shizuku / root 只决定「谁去读」，文本本身还是
            // system 进程里的 hook 交过来的，模块没启用时一行权限写得再绿也白搭
            val moduleDetail = lsposedVersion(xposedService)
            RequirementRow(
                title = stringResource(R.string.requirement_module),
                content = if (xposedService == null) {
                    stringResource(R.string.requirement_disconnected)
                } else if (moduleDetail.isBlank()) {
                    stringResource(R.string.permission_granted)
                } else {
                    moduleDetail
                },
                ready = xposedService != null,
                onClick = { openLsposedManager(context) },
            )
            RequirementRow(
                title = stringResource(
                    if (isShizukuMode) R.string.permission_shizuku_status else R.string.permission_root_status,
                ),
                content = stringResource(if (permissionGranted) R.string.permission_granted else R.string.permission_missing),
                ready = permissionGranted,
                onClick = { openAppDetails(context) },
            )
            // 通知这一行答的是「提醒真能弹出来吗」，不是「权限给没给」：
            // 应用级开关开着、某条渠道被单独关掉时，发给它的通知会被系统直接丢掉
            val notificationReady = notificationsEnabled && blockedNotificationChannelName == null
            RequirementRow(
                title = stringResource(R.string.requirement_notification),
                content = when {
                    !notificationsEnabled -> stringResource(R.string.permission_missing)
                    blockedNotificationChannelName != null -> stringResource(
                        R.string.permission_notification_channel_blocked,
                        stringResource(blockedNotificationChannelName),
                    )
                    else -> stringResource(R.string.permission_granted)
                },
                ready = notificationReady,
                onClick = { openNotificationSettings(context) },
            )
            // 邮箱验证码开着才有这一行：QQ 邮箱 App 的通知一关，通知监听这条主通道就断了
            if (showQqMailNotifyReminder) {
                RequirementRow(
                    title = stringResource(R.string.requirement_qq_mail_notify),
                    content = stringResource(R.string.mail_code_qq_app_notify_blocked),
                    ready = false,
                    onClick = { MailCodeAccess.openMailAppNotificationSettings(context) },
                )
            }

            // 授权码失效：后台每一轮都在失败、一封码也收不到，而界面上别处没有任何痕迹
            if (showMailAuthReminder) {
                RequirementRow(
                    title = stringResource(R.string.mail_code_auth_failed_title),
                    content = stringResource(R.string.mail_code_progress_status_auth),
                    ready = false,
                    onClick = { context.startActivity(Intent(context, MailCodeActivity::class.java)) },
                )
            }

            // 短信验证码开着、短信权限却没授：这里给一个能点的入口，别只让用户去开关上重来一遍
            if (showSmsPermissionReminder) {
                RequirementRow(
                    title = stringResource(R.string.requirement_sms),
                    content = stringResource(R.string.requirement_tap_to_grant),
                    ready = false,
                    onClick = onRequestSmsPermission,
                )
            }

            RequirementRow(
                title = stringResource(R.string.battery_status),
                content = stringResource(
                    if (batteryUnrestricted) R.string.battery_state_ok else R.string.battery_state_limited,
                ),
                ready = batteryUnrestricted,
                onClick = { openBatterySettings(context) },
            )
            // 「不提示」是用户主动关掉，不是「已就绪」：原来固定绿勾，配着「不提示」两个字，
            // 用户排查「为什么复制链接没弹提示」时正好被它骗过去；也不该报警（那是自己选的），
            // 所以走中性色
            val jumpTone = jumpNotifyTone(jumpNotificationMode)
            RequirementRow(
                title = stringResource(R.string.requirement_jump_notification),
                content = jumpNotificationModeLabel(jumpNotificationMode),
                ready = jumpTone == JumpNotifyTone.Ready,
                neutral = jumpTone == JumpNotifyTone.Neutral,
                bottomPadding = 0.dp,
            )
        }
    }
}

@Composable
internal fun RequirementRow(
    title: String,
    content: String,
    ready: Boolean,
    bottomPadding: Dp = ListRowVerticalPadding,
    onClick: (() -> Unit)? = null,
    /** 既不算「已就绪」也不算「有问题」：用户主动关掉的项，如实陈述就够。 */
    neutral: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // 这里以前是 Box：两行文字会叠在同一个左上角，标题和状态糊成一团
        Column(modifier = Modifier.weight(1f)) {
            InfoText(
                title = title,
                content = content,
                contentColor = when {
                    neutral -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                    ready -> StatusColors.SuccessText
                    else -> StatusColors.WarningText
                },
            )
        }
        if (onClick != null) {
            Icon(
                modifier = Modifier.padding(start = SpacingSm).size(16.dp),
                imageVector = MiuixIcons.ChevronForward,
                contentDescription = stringResource(R.string.requirement_tap_to_grant),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
    if (bottomPadding > 0.dp) Spacer(Modifier.height(bottomPadding))
}

@Composable
internal fun InfoText(
    title: String,
    content: String,
    bottomPadding: Dp = 0.dp,
    contentColor: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
) {
    // 走 textStyles 而不是手写 fontSize + Medium：设置页的标题是 headline1 的常规字重，
    // 这里多压一道 Medium 会让同一个字号看起来比别处更粗
    Text(
        text = title,
        style = MiuixTheme.textStyles.headline1,
        color = MiuixTheme.colorScheme.onSurface,
    )
    Text(
        text = content,
        style = MiuixTheme.textStyles.body2,
        color = contentColor,
        modifier = Modifier.padding(top = SpacingXxs, bottom = bottomPadding),
    )
}

internal fun lsposedVersion(service: XposedService?): String {
    if (service == null) return ""
    return runCatching {
        "${service.frameworkVersion} (${service.frameworkVersionCode})"
    }.getOrDefault("")
}





@Composable
internal fun workModeLabel(value: String): String = stringResource(
    if (value == Config.CLIPBOARD_MONITOR_MODE_SHIZUKU) {
        R.string.clipboard_monitor_mode_shizuku
    } else {
        R.string.clipboard_monitor_mode_lsposed
    },
)
