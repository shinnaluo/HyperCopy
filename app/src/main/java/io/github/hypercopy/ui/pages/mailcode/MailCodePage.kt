package io.github.hypercopy.ui.pages.mailcode

import android.content.Context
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
import io.github.hypercopy.HyperLog
import io.github.hypercopy.HyperLog.TAG
import io.github.hypercopy.R
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.mail.MailCodeAccess
import io.github.hypercopy.mail.MailCodePoller
import io.github.hypercopy.mail.MailPackages
import io.github.hypercopy.mail.MailPollPolicy
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.components.SmsCodeTextDialog
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.AppTimeText
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 「立即检查」撞上已在跑的那一轮时最多等多久：一轮收信正常几秒，长到 15 秒就别让它干等了。 */
private const val BusyWaitMillis = 15_000L

private const val BusyWaitStepMillis = 300L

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
    /** 总开关改动：写盘与排/撤闹钟由调用方（设置页那次也一样）统一做。 */
    onMailCodeEnabledChange: (Boolean) -> Unit,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = PageBottomInset,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()
    val settingsRepository = remember { SettingsRepository(context.applicationContext) }

    // 整页要的十项状态一次读齐：以前是 9 个 remember 各读一遍 prefs，回前台再读 9 遍，
    // 其中两项还要问 PackageManager / AppOps
    var info by remember { mutableStateOf(readMailCodeInfo(settingsRepository, context)) }
    var checking by remember { mutableStateOf(false) }
    // 「立即检查」没跑起来时在那一行补一句原因；能跑起来就清空，交给状态卡自己说话
    var checkNote by remember { mutableStateOf<Int?>(null) }
    var showAddressDialog by remember { mutableStateOf(false) }
    var showAuthDialog by remember { mutableStateOf(false) }
    var showPackagesDialog by remember { mutableStateOf(false) }

    // 回前台时读的这一批都问系统（PackageManager / AppOps / prefs），放 IO 上跑：
    // 从系统设置页回来正好是页面第一帧，主线程上做这些能看见掉帧
    suspend fun refresh() {
        info = withContext(Dispatchers.IO) { readMailCodeInfo(settingsRepository, context) }
    }

    // 从系统设置里回来（授权、开关通知）要立刻反映出来，和首页那几行权限提示同一个道理
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) coroutineScope.launch { refresh() }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // 定时检查什么时候会跑：三种「跑不起来」的原因分开说，别让用户盯着「上次检查」干等
    val nextPollText = when {
        !info.enabled -> stringResource(R.string.mail_code_next_poll_off)
        !info.imapConfigured -> stringResource(R.string.mail_code_next_poll_unconfigured)
        else -> MailPollPolicy.nextPollAtMillis(
            lastPollAt = info.lastPollAt,
            hour = java.time.LocalTime.now().hour,
            emptyStreak = info.emptyStreak,
        )?.let { AppTimeText.dateTime(it) }
            ?: stringResource(R.string.mail_code_next_poll_pending)
    }

    val statusReady = info.status == Config.MAIL_STATUS_OK
    val statusText = stringResource(
        when (info.status) {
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
        // 总开关放在最前面：这一页其余各行讲的都是「配置齐不齐」，开关关着时全都
        // 跑不起来，而以前从首页「授权码失效」那条提醒直接进来，根本看不到开关在哪
        item {
            MailSwitchCard(
                enabled = info.enabled,
                onEnabledChange = { next ->
                    info = info.copy(enabled = next)
                    onMailCodeEnabledChange(next)
                },
            )
        }
        // 图片码对所有邮箱都生效（通知里的图 + IMAP 邮件里的图），所以单独一张卡放在这里，
        // 不跟 QQ 邮箱那几行混在一起
        item {
            MailOcrCard(
                enabled = info.ocrEnabled,
                onEnabledChange = {
                    val next = !info.ocrEnabled
                    info = info.copy(ocrEnabled = next)
                    settingsRepository.persistMailOcrEnabled(next)
                },
            )
        }
        item { GroupHeader(stringResource(R.string.mail_code_qq_title)) }
        item {
            MailQqCard(
                connected = qqMailConnected(
                    notificationGranted = info.notificationGranted,
                    qqMailBlocked = info.qqMailBlocked,
                    imapConfigured = info.imapConfigured,
                ),
                // 总开关关着时这张卡不能写「已接入」：整条链路都不跑，页面顶上那句
                // 和这里必须是同一个口径
                masterEnabled = info.enabled,
                notificationGranted = info.notificationGranted,
                qqMailBlocked = info.qqMailBlocked,
                address = info.address,
                authCode = info.authCode,
                onOpenNotificationAccess = onOpenNotificationAccess,
                onOpenMailAppNotifications = onOpenMailAppNotifications,
                onEditAddress = { showAddressDialog = true },
                onEditAuth = { showAuthDialog = true },
            )
        }
        item { GroupHeader(stringResource(R.string.mail_code_progress_title)) }
        item {
            MailProgressCard(
                statusText = statusText,
                statusReady = statusReady,
                statusAt = info.statusAt,
                lastPollAt = info.lastPollAt,
                nextPollText = nextPollText,
                checking = checking,
                noteRes = checkNote,
                onCheckNow = {
                    if (!checking) {
                        checking = true
                        checkNote = null
                        coroutineScope.launch {
                            // null = 收信真抛了。以前这里 getOrDefault(Ran) 把它扮成「跑完了」，
                            // 界面上和「跑完但没新码」一模一样，用户看不出这轮压根没跑
                            val result = withContext(Dispatchers.IO) {
                                runCatching { MailCodePoller.pollNow(context.applicationContext) }
                                    // 抛了就留一条日志，别像另一条补查路径那样静默（那边是 HyperLog.d）
                                    .onFailure { HyperLog.d(TAG, "manual mail poll failed", it) }
                                    .getOrNull()
                            }
                            // 已经有一轮在跑（定时闹钟或通知监听顺手触发的那次）：等它收工再读数，
                            // 否则读到的还是上一轮的结果，看着像点了没反应
                            var stillRunning = false
                            if (result == MailCodePoller.MailPollResult.SkippedBusy) {
                                var waited = 0L
                                while (MailCodePoller.isBusy && waited < BusyWaitMillis) {
                                    delay(BusyWaitStepMillis)
                                    waited += BusyWaitStepMillis
                                }
                                // 等满 15 秒还没收工：刷新读到的仍是上一轮的结论，得说一句
                                stillRunning = MailCodePoller.isBusy
                            }
                            checkNote = manualCheckNoteRes(result, stillRunning)
                            checking = false
                            refresh()
                        }
                    }
                },
            )
        }
        item { GroupHeader(stringResource(R.string.mail_code_others_title)) }
        // 通知使用权没给的时候这三家一条也收不到，摘要要跟着改口
        item { MailOthersCard(notificationGranted = info.notificationGranted) }
        item { GroupHeader(stringResource(R.string.mail_clients_title)) }
        item { MailClientsCard(extraPackages = info.extraPackages, onEditPackages = { showPackagesDialog = true }) }
        item { MailFootnote() }
    }

    SmsCodeTextDialog(
        show = showAddressDialog,
        title = stringResource(R.string.mail_code_address),
        summary = stringResource(R.string.mail_code_address_dialog_summary),
        initial = info.address,
        placeholder = stringResource(R.string.mail_code_address_hint),
        singleLine = true,
        onDismissRequest = { showAddressDialog = false },
        onSave = { value ->
            showAddressDialog = false
            val address = value.trim()
            // 换了账号，上一条结论（授权失败 / 网络失败 / 正常）都不再针对这个邮箱：
            // 和换授权码一样归零，不然卡片上会挂着上一个账号的判定和它的时间
            info = info.copy(address = address, status = Config.MAIL_STATUS_NONE, statusAt = 0L)
            settingsRepository.persistMailQqAddress(address)
            settingsRepository.persistMailStatus(Config.MAIL_STATUS_NONE, 0L)
            // 账号变了，游标跟着清零：否则新账号里 UID 小于旧游标的邮件会被跳过。
            // UIDVALIDITY 也一起清：留着旧值的话，第一轮会被判成「服务器把 UID 重新数过」，
            // 白白多记一条「跳过 N 封」
            settingsRepository.persistMailLastUid(0L)
            settingsRepository.persistMailUidValidity(0L)
            // 账号刚变过，退避的「最近没收到码」已经不成立，清零后重排闹钟
            MailCodePoller.resetBackoff(context.applicationContext)
        },
    )

    SmsCodeTextDialog(
        show = showAuthDialog,
        title = stringResource(R.string.mail_code_auth),
        summary = stringResource(R.string.mail_code_auth_dialog_summary),
        initial = info.authCode,
        placeholder = stringResource(R.string.mail_code_auth_hint),
        singleLine = true,
        onDismissRequest = { showAuthDialog = false },
        onSave = { value ->
            showAuthDialog = false
            val code = value.trim()
            info = info.copy(authCode = code, status = Config.MAIL_STATUS_NONE, statusAt = 0L)
            settingsRepository.persistMailQqAuthCode(code)
            settingsRepository.persistMailStatus(Config.MAIL_STATUS_NONE, 0L)
            // 换了授权码：上次是「认证失败」的结论和退避都不该带进新一轮
            MailCodePoller.resetBackoff(context.applicationContext)
        },
    )

    SmsCodeTextDialog(
        show = showPackagesDialog,
        title = stringResource(R.string.mail_extra_packages_title),
        summary = stringResource(R.string.mail_extra_packages_dialog_summary),
        initial = MailPackages.parse(info.extraPackages).joinToString("\n"),
        placeholder = stringResource(R.string.mail_extra_packages_hint),
        singleLine = false,
        onDismissRequest = { showPackagesDialog = false },
        onSave = { value ->
            showPackagesDialog = false
            // 解析交给 MailPackages：按逗号/换行切开、去重、去空白
            val merged = MailPackages.parse(value).joinToString("\n")
            info = info.copy(extraPackages = merged)
            settingsRepository.persistMailExtraPackages(merged)
        },
    )
}

/**
 * QQ 邮箱是不是真能取到码：两条通道任意一条通就算通。
 *
 * 通知监听这条路要同时满足「拿到通知使用权」和「QQ 邮箱自己的通知没被关」——
 * 只有使用权、通知被关掉，一条都收不到；IMAP 那条只看地址和授权码齐不齐。
 * 两条都不通的时候卡片头上不能写「已接入」。
 */
internal fun qqMailConnected(
    notificationGranted: Boolean,
    qqMailBlocked: Boolean?,
    imapConfigured: Boolean,
): Boolean = (notificationGranted && qqMailBlocked == false) || imapConfigured

/**
 * 「立即检查」没开跑时补的那一句话。
 *
 * 跑起来（[MailCodePoller.MailPollResult.Ran]）不用说，状态卡会自己变；
 * 撞上正在跑的那一轮（`SkippedBusy`）页面已经等它跑完再读数，也不用再说一句。
 */
internal fun checkSkippedNoteRes(result: MailCodePoller.MailPollResult): Int? = when (result) {
    MailCodePoller.MailPollResult.SkippedOff -> R.string.mail_code_check_skipped_off
    MailCodePoller.MailPollResult.SkippedNoAccount -> R.string.mail_code_check_skipped_no_account
    MailCodePoller.MailPollResult.Ran, MailCodePoller.MailPollResult.SkippedBusy -> null
}

/**
 * 「立即检查」这一下之后要不要补话。
 *
 * [checkSkippedNoteRes] 只管「压根没开跑」的两种；这里补上另外两条以前没有出口的路：
 * 收信抛了异常（`result == null`）、以及撞上正在跑的那一轮、等满 [BusyWaitMillis] 还没收工
 * （[stillRunning]）。这两条路上页面都会刷新，读到的却仍是上一轮的结论——不说明白，
 * 和「跑完没新码」长得一样，用户会以为按钮没反应。
 */
internal fun manualCheckNoteRes(
    result: MailCodePoller.MailPollResult?,
    stillRunning: Boolean = false,
): Int? = when {
    result == null -> R.string.mail_code_check_failed
    result == MailCodePoller.MailPollResult.SkippedBusy ->
        if (stillRunning) R.string.mail_code_check_still_running else null
    else -> checkSkippedNoteRes(result)
}

/** 这一页要显示的全部状态，一次读齐：省得 9 个 remember 各读一遍 prefs。 */
internal data class MailCodeInfo(
    val notificationGranted: Boolean = false,
    /** null = 没装 QQ 邮箱；true = 通知被关掉；false = 正常 */
    val qqMailBlocked: Boolean? = null,
    val address: String = "",
    val authCode: String = "",
    val status: String = Config.MAIL_STATUS_NONE,
    val statusAt: Long = 0L,
    val lastPollAt: Long = 0L,
    val ocrEnabled: Boolean = false,
    val extraPackages: String = "",
    /** 总开关；关着的时候定时检查根本不会排，界面要说清楚这件事。 */
    val enabled: Boolean = false,
    /** 地址 + 授权码是否齐全：缺一样闹钟也排不上，和「关着」是两回事。 */
    val imapConfigured: Boolean = false,
    val emptyStreak: Int = 0,
)

/**
 * 读一次页面状态。
 *
 * 这些字段读坏了只影响自己那一栏：以前任何一个抛异常整页就打不开，
 * 现在各自兜底，坏配置当默认值用。
 */
internal fun readMailCodeInfo(settings: SettingsRepository, context: Context): MailCodeInfo = MailCodeInfo(
    notificationGranted = runCatching { MailCodeAccess.isGranted(context) }.getOrDefault(false),
    qqMailBlocked = runCatching { MailCodeAccess.qqMailNotificationsBlocked(context) }.getOrNull(),
    address = runCatching { settings.readMailQqAddress() }.getOrDefault(""),
    authCode = runCatching { settings.readMailQqAuthCode() }.getOrDefault(""),
    status = runCatching { settings.readMailStatus() }.getOrDefault(Config.MAIL_STATUS_NONE),
    statusAt = runCatching { settings.readMailStatusAt() }.getOrDefault(0L),
    lastPollAt = runCatching { settings.readMailLastPollAt() }.getOrDefault(0L),
    ocrEnabled = runCatching { settings.readMailOcrEnabled() }.getOrDefault(false),
    // 直接存原始字符串，解析交给 MailPackages，省得两处各写一遍规则
    extraPackages = runCatching { settings.readMailExtraPackages() }.getOrDefault(""),
    enabled = runCatching { settings.readMailCodeEnabled() }.getOrDefault(false),
    imapConfigured = runCatching { settings.hasMailImapAccount() }.getOrDefault(false),
    emptyStreak = runCatching { settings.readMailEmptyStreak() }.getOrDefault(0),
)
