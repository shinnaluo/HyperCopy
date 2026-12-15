package io.github.hypercopy.ui.pages.mailcode

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.hypercopy.Config
import io.github.hypercopy.R
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.mail.MailCodeAccess
import io.github.hypercopy.mail.MailCodePoller
import io.github.hypercopy.mail.MailPackages
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.components.SettingsRow
import io.github.hypercopy.ui.components.SettingsStatus
import io.github.hypercopy.ui.components.SmsCodeTextDialog
import io.github.hypercopy.ui.components.SwitchAction
import io.github.hypercopy.ui.framework.AppTimeText
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.StatusColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Community
import top.yukonga.miuix.kmp.icon.extended.Copy
import top.yukonga.miuix.kmp.icon.extended.Edit
import top.yukonga.miuix.kmp.icon.extended.Forward
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.extended.Theme
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.unit.dp

/**
 * 邮箱验证码的详情页。
 *
 * 设置列表里只有一个开关和「QQ 邮箱已接入」这一行摘要，具体到「哪一个邮箱到哪一步」放在这里：
 * 每个邮箱一行状态，QQ 邮箱展开成通知使用权、邮件 App 通知、地址、授权码四件事。
 *
 * 授权码在界面上永远只露末四位，弹窗里才可编辑；它和其它设置项一起存在 prefs 里，
 * 导出时由 `SettingsRepository.exportSettings` 统一跳过。
 */
@Composable
fun MailCodePage(
    modifier: Modifier = Modifier,
    onOpenNotificationAccess: () -> Unit,
    onOpenMailAppNotifications: () -> Unit,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = 16.dp,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val settingsRepository = remember { SettingsRepository(context.applicationContext) }

    var notificationGranted by remember { mutableStateOf(MailCodeAccess.isGranted(context)) }
    // null = 没装 QQ 邮箱；true = 通知被关掉；false = 正常
    var qqMailBlocked by remember { mutableStateOf(MailCodeAccess.qqMailNotificationsBlocked(context)) }
    var address by remember { mutableStateOf(settingsRepository.readMailQqAddress()) }
    var authCode by remember { mutableStateOf(settingsRepository.readMailQqAuthCode()) }
    var status by remember { mutableStateOf(settingsRepository.readMailStatus()) }
    var statusAt by remember { mutableStateOf(settingsRepository.readMailStatusAt()) }
    var lastPollAt by remember { mutableStateOf(settingsRepository.readMailLastPollAt()) }
    var checking by remember { mutableStateOf(false) }
    var showAddressDialog by remember { mutableStateOf(false) }
    var showAuthDialog by remember { mutableStateOf(false) }
    var ocrEnabled by remember { mutableStateOf(settingsRepository.readMailOcrEnabled()) }
    // 直接存原始字符串，解析交给 MailPackages，省得两处各写一遍规则
    var extraPackages by remember { mutableStateOf(settingsRepository.readMailExtraPackages()) }
    var showPackagesDialog by remember { mutableStateOf(false) }

    fun refresh() {
        notificationGranted = MailCodeAccess.isGranted(context)
        qqMailBlocked = MailCodeAccess.qqMailNotificationsBlocked(context)
        address = settingsRepository.readMailQqAddress()
        authCode = settingsRepository.readMailQqAuthCode()
        status = settingsRepository.readMailStatus()
        statusAt = settingsRepository.readMailStatusAt()
        lastPollAt = settingsRepository.readMailLastPollAt()
        ocrEnabled = settingsRepository.readMailOcrEnabled()
        extraPackages = settingsRepository.readMailExtraPackages()
    }

    // 从系统设置里回来（授权、开关通知）要立刻反映出来，和首页那几行权限提示同一个道理
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val statusReady = status == Config.MAIL_STATUS_OK
    val statusText = stringResource(
        when (status) {
            Config.MAIL_STATUS_OK -> R.string.mail_code_progress_status_ok
            Config.MAIL_STATUS_AUTH -> R.string.mail_code_progress_status_auth
            Config.MAIL_STATUS_NETWORK -> R.string.mail_code_progress_status_network
            else -> R.string.mail_code_progress_status_none
        },
    )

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
        item { GroupHeader(stringResource(R.string.mail_code_qq_title)) }
        item {
            Card {
                SettingsRow(
                    icon = MiuixIcons.Forward,
                    title = stringResource(R.string.mail_code_qq_title),
                    summary = stringResource(R.string.mail_code_qq_ready),
                    trailing = { SettingsStatus(stringResource(R.string.mail_code_status_ready)) },
                )
                SettingsActionWithArrow(
                    icon = MiuixIcons.Theme,
                    title = stringResource(R.string.mail_code_notify_access),
                    summary = stringResource(
                        if (notificationGranted) R.string.mail_code_notify_access_granted
                        else R.string.mail_code_notify_access_missing,
                    ),
                    onClick = onOpenNotificationAccess,
                )
                // 邮件 App 自己的通知才是主通道：它关着，通知监听一条都收不到
                SettingsActionWithArrow(
                    icon = MiuixIcons.Community,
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
                    onClick = { showAddressDialog = true },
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
                    onClick = { showAuthDialog = true },
                )
                // 图片码只走 IMAP 这条路：通知里没有图片可认
                SwitchAction(
                    icon = MiuixIcons.Theme,
                    title = stringResource(R.string.mail_code_ocr_title),
                    summary = stringResource(R.string.mail_code_ocr_summary),
                    checked = ocrEnabled,
                    onCheckedChange = {
                        ocrEnabled = !ocrEnabled
                        settingsRepository.persistMailOcrEnabled(ocrEnabled)
                    },
                )
            }
        }
        item { GroupHeader(stringResource(R.string.mail_code_progress_title)) }
        item {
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
                            color = if (statusReady) {
                                StatusColors.SuccessText
                            } else {
                                StatusColors.WarningText
                            },
                        )
                    },
                )
                if (statusAt > 0L && !statusReady) {
                    SettingsRow(
                        title = statusText,
                        summary = AppTimeText.dateTime(statusAt),
                    )
                }
                SettingsActionWithArrow(
                    icon = MiuixIcons.Refresh,
                    title = stringResource(R.string.mail_code_check_now),
                    summary = if (checking) {
                        stringResource(R.string.mail_code_check_running)
                    } else {
                        stringResource(R.string.mail_code_footnote)
                    },
                    onClick = {
                        if (!checking) {
                            checking = true
                            coroutineScope.launch {
                                withContext(Dispatchers.IO) {
                                    runCatching { MailCodePoller.pollNow(context.applicationContext) }
                                }
                                checking = false
                                refresh()
                            }
                        }
                    },
                )
            }
        }
        // 其余邮箱走同一条通知监听，只是没有 IMAP 授权码这条路；进度摆出来比藏起来清楚
        item { GroupHeader(stringResource(R.string.mail_code_others_title)) }
        item {
            Card {
                listOf(
                    R.string.mail_code_net_ease,
                    R.string.mail_code_gmail,
                    R.string.mail_code_outlook,
                ).forEach { titleRes ->
                    SettingsRow(
                        title = stringResource(titleRes),
                        summary = stringResource(R.string.mail_code_status_pending),
                    )
                }
            }
        }
        // 内置名单兜不住小众客户端，留一个自己能加包的入口，省得等版本更新
        item { GroupHeader(stringResource(R.string.mail_clients_title)) }
        item {
            Card {
                SettingsActionWithArrow(
                    icon = MiuixIcons.Community,
                    title = stringResource(R.string.mail_extra_packages_title),
                    summary = if (extraPackages.isBlank()) {
                        stringResource(R.string.mail_extra_packages_summary_empty)
                    } else {
                        stringResource(
                            R.string.mail_extra_packages_summary_filled,
                            MailPackages.parse(extraPackages).size,
                        )
                    },
                    onClick = { showPackagesDialog = true },
                )
                SettingsRow(
                    icon = MiuixIcons.Forward,
                    title = stringResource(R.string.mail_clients_builtin_title),
                    summary = stringResource(R.string.mail_clients_builtin_summary),
                )
            }
        }
        item {
            Text(
                text = stringResource(R.string.mail_code_footnote),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.fillMaxWidth().padding(top = SpacingMd),
            )
        }
    }

    SmsCodeTextDialog(
        show = showAddressDialog,
        title = stringResource(R.string.mail_code_address),
        summary = stringResource(R.string.mail_code_address_dialog_summary),
        initial = address,
        placeholder = stringResource(R.string.mail_code_address_hint),
        singleLine = true,
        onDismissRequest = { showAddressDialog = false },
        onSave = { value ->
            showAddressDialog = false
            address = value.trim()
            settingsRepository.persistMailQqAddress(address)
            // 账号变了，游标跟着清零：否则新账号里 UID 小于旧游标的邮件会被跳过
            settingsRepository.persistMailLastUid(0L)
            // 账号刚变过，退避的「最近没收到码」已经不成立，清零后重排闹钟
            MailCodePoller.resetBackoff(context.applicationContext)
        },
    )

    SmsCodeTextDialog(
        show = showAuthDialog,
        title = stringResource(R.string.mail_code_auth),
        summary = stringResource(R.string.mail_code_auth_dialog_summary),
        initial = authCode,
        placeholder = stringResource(R.string.mail_code_auth_hint),
        singleLine = true,
        onDismissRequest = { showAuthDialog = false },
        onSave = { value ->
            showAuthDialog = false
            authCode = value.trim()
            settingsRepository.persistMailQqAuthCode(authCode)
            settingsRepository.persistMailStatus(Config.MAIL_STATUS_NONE, 0L)
            // 换了授权码：上次是「认证失败」的结论和退避都不该带进新一轮
            MailCodePoller.resetBackoff(context.applicationContext)
        },
    )

    SmsCodeTextDialog(
        show = showPackagesDialog,
        title = stringResource(R.string.mail_extra_packages_title),
        summary = stringResource(R.string.mail_extra_packages_dialog_summary),
        initial = MailPackages.parse(extraPackages).joinToString("\n"),
        placeholder = stringResource(R.string.mail_extra_packages_hint),
        singleLine = false,
        onDismissRequest = { showPackagesDialog = false },
        onSave = { value ->
            showPackagesDialog = false
            // 解析交给 MailPackages：按逗号/换行切开、去重、去空白
            extraPackages = MailPackages.parse(value).joinToString("\n")
            settingsRepository.persistMailExtraPackages(extraPackages)
        },
    )
}
