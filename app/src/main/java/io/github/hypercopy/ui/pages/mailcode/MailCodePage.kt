package io.github.hypercopy.ui.pages.mailcode

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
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
import io.github.hypercopy.ui.components.SmsCodeTextDialog
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
            MailQqCard(
                notificationGranted = notificationGranted,
                qqMailBlocked = qqMailBlocked,
                address = address,
                authCode = authCode,
                ocrEnabled = ocrEnabled,
                onOpenNotificationAccess = onOpenNotificationAccess,
                onOpenMailAppNotifications = onOpenMailAppNotifications,
                onEditAddress = { showAddressDialog = true },
                onEditAuth = { showAuthDialog = true },
                onToggleOcr = {
                    ocrEnabled = !ocrEnabled
                    settingsRepository.persistMailOcrEnabled(ocrEnabled)
                },
            )
        }
        item { GroupHeader(stringResource(R.string.mail_code_progress_title)) }
        item {
            MailProgressCard(
                statusText = statusText,
                statusReady = statusReady,
                statusAt = statusAt,
                lastPollAt = lastPollAt,
                checking = checking,
                onCheckNow = {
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
        item { GroupHeader(stringResource(R.string.mail_code_others_title)) }
        item { MailOthersCard() }
        item { GroupHeader(stringResource(R.string.mail_clients_title)) }
        item { MailClientsCard(extraPackages = extraPackages, onEditPackages = { showPackagesDialog = true }) }
        item { MailFootnote() }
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
