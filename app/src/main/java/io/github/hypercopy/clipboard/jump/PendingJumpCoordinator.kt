package io.github.hypercopy.clipboard.jump

import io.github.hypercopy.HyperLog.TAG
import android.Manifest
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.app.Notification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.hypercopy.App
import io.github.hypercopy.AppIconCache
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.clipboard.privileged.ActivityLaunchStrategy
import io.github.hypercopy.clipboard.privileged.toViewIntent
import io.github.hypercopy.clipboard.privileged.MiuiXmsfNetworkBlocker
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.history.JumpHistoryRepository
import io.github.hypercopy.data.packageLabel
import io.github.hypercopy.data.history.JumpResult
import io.github.hypercopy.data.AppIoScope
import io.github.hypercopy.data.rules.RuleUsageStore
import io.github.hypercopy.data.settings.JumpDelivery
import io.github.hypercopy.data.settings.JumpNotificationMode
import io.github.hypercopy.data.settings.jumpDelivery
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.data.systemlink.SystemLinkRepository
import io.github.hypercopy.notify.AppNotificationChannels
import io.github.hypercopy.notify.canDeliverNotification
import io.github.hypercopy.notify.shouldStartIslandNetworkBlock
import io.github.hypercopy.notify.FocusIslandSlot
import io.github.hypercopy.ui.activities.JumpChoiceActivity
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.framework.isPermissionGranted
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.launch

object PendingJumpCoordinator {
    private const val NOTIFICATION_ID = 2001
    private const val EXPIRE_MILLIS = 5_000L

    /** 有候选可挑时窗口放宽到 8 秒：够看清两个按钮，又不至于在状态栏赖着不走。 */
    private const val CHOICE_EXPIRE_MILLIS = 8_000L

    /** 8 秒没动就收成小岛，小岛再留这么久；仍没点就彻底消失。 */
    private const val SMALL_EXPIRE_MILLIS = 5_000L

    /**
     * 同一个落点在这段时间内再来一次，一律当成「同一次复制被送了两遍」。
     *
     * 比大岛寿命（多候选时 8 + 5 秒）短一点：岛上那条还挂着时靠 pending 判，过了时限
     * 之后靠这个窗口兜；窗口再长，用户隔十几秒真的又复制一次同一条链接就会被平白吞掉。
     */
    private const val SAME_TARGET_WINDOW_MILLIS = 10_000L

    /** 文本里的 http(s) 链接：取到空白或中文标点为止。 */
    private val URL_PATTERN = Regex("https?://[^\\s\"'<>，。；、！？【】（）《》「」]+", RegexOption.IGNORE_CASE)

    /** 候选页最多列这么多条。和候选解析共用同一个数，免得两边各改一处。 */
    private const val MAX_CHOICES = Config.MAX_JUMP_CHOICES
    private val handler = Handler(Looper.getMainLooper())
    // 两个工作线程改为懒创建：默认「直接跳转」模式根本用不到它们，不必一进程就占两个线程
    private val notificationHandler by lazy {
        Handler(HandlerThread("HyperCopyJumpNotification").apply { start() }.looper)
    }
    private val nextId = AtomicLong(1L)
    @Volatile
    private var pending: Entry? = null

    /** 最近一次真上岛的落点指纹与时刻：给「岛上那条已经过期了」这一路兜底。 */
    @Volatile
    private var lastTargetKey: String? = null
    @Volatile
    private var lastTargetAt = 0L

    fun submit(
        context: Context,
        jump: PendingJump,
        clearClipboardAfterJump: Boolean = false,
        alternatives: List<PendingJump> = emptyList(),
        sourceText: String = "",
    ) {
        // 同一个落点不该连着上两次岛。
        //
        // 夸克这类 App 复制分享时会把同一件事写两次剪贴板：先写纯链接，紧接着写一整段
        // 「我用夸克网盘分享了…链接：https://…」。两次文本不同，上层的文本去重挡不住，
        // 于是同一条链接连弹两次——用户看到的就是「弹了两次」。
        //
        // 判重靠「落点指纹」而不是「正在显示的那一条」：只看 pending 会漏两种情况——
        // ① 落点 Intent 不带 data（只按包名拉起 App），指纹得退回剪贴板原文里的链接；
        // ② 上一条已经过了时限（或已收成小岛被点掉），pending 清空，同一个链接再送进来
        //    就当成全新的了。第二种正是「装上新版还是弹两次」的原因，所以再多记一份
        //    最近一次上岛的指纹与时刻，[SAME_TARGET_WINDOW_MILLIS] 内同指纹一律不再弹。
        val targetKey = targetKey(jump, sourceText)
        if (isShowingSameTarget(targetKey)) {
            HyperLog.d(TAG, "same target already on island, skip duplicate: ${jump.packageName} key=$targetKey")
            return
        }
        val appContext = context.applicationContext
        val configured = SettingsRepository(appContext).readJumpNotificationModeSetting()
        when (jumpDelivery(configured)) {
            JumpDelivery.Launch -> {
                launch(appContext, jump, clearClipboardAfterJump, sourceText)
                return
            }
            JumpDelivery.Notify -> Unit
        }
        val mode = configured
        if (!canPostJumpNotification(appContext, mode)) {
            HyperLog.d(TAG, "jump notification unavailable, launch directly")
            launch(appContext, jump, clearClipboardAfterJump, sourceText)
            return
        }

        val id = nextId.getAndIncrement()
        val entry = Entry(id, jump, clearClipboardAfterJump, alternatives = alternatives, sourceText = sourceText)
        entry.expireRunnable = Runnable { expire(appContext, id) }
        entry.collapseRunnable = Runnable { collapseToSmallIsland(appContext, id) }
        pending?.cancel(appContext)
        pending = entry
        rememberTarget(targetKey)
        createChannel(appContext, mode)
        notificationHandler.post { postNotification(appContext, entry, mode) }
        if (jump is PendingJump.WebViewJump) {
            entry.preload = HeadlessWebViewResolver.preload(
                appContext,
                jump.url,
                jump.packageName,
                clearClipboardAfterJump,
                expectedText = sourceText,
                smallWindow = jump.smallWindow,
            )
        }
        armLifetime(entry, mode, alternatives)
    }

    /**
     * 给这一次跳转定时限。三条路：
     *
     * - 单候选 —— 5 秒，老样子；
     * - 多候选 + 超级岛 —— 大岛 8 秒（两个按钮），到点收成小岛，小岛再留 5 秒，没点就消失；
     * - 多候选 + 普通/实时通知 —— 没有「小岛」这回事，就按 8 秒结束。
     *
     * 三种情况的区别只在「谁先到点」，跟发通知本身无关，所以单独拿出来：
     * submit() 那条线已经够长，时限混在里面看不出是配置还是流程。
     */
    private fun armLifetime(entry: Entry, mode: JumpNotificationMode, alternatives: List<PendingJump>) {
        val island = mode == JumpNotificationMode.MiuiIsland
        if (island) {
            // 焦点位只有一个：先登记「跳转岛占着」，验证码岛会等我们走完再上（见 FocusIslandSlot）
            FocusIslandSlot.holdJump(if (alternatives.isEmpty()) EXPIRE_MILLIS else CHOICE_EXPIRE_MILLIS + SMALL_EXPIRE_MILLIS)
        }
        when {
            alternatives.isEmpty() -> handler.postDelayed(entry.expireRunnable, EXPIRE_MILLIS)
            island -> {
                handler.postDelayed(entry.collapseRunnable, CHOICE_EXPIRE_MILLIS)
                handler.postDelayed(entry.expireRunnable, CHOICE_EXPIRE_MILLIS + SMALL_EXPIRE_MILLIS)
            }
            else -> handler.postDelayed(entry.expireRunnable, CHOICE_EXPIRE_MILLIS)
        }
    }

    /**
     * 大岛到点：撤掉两个按钮，只留图标和一行字收成小岛。
     *
     * 重新发一次同一个通知 ID，超时改成 [SMALL_EXPIRE_MILLIS]；点小岛会走
     * [expand] 把大岛重新展开（[Config.ACTION_EXPAND_JUMP]）。
     */
    private fun collapseToSmallIsland(context: Context, id: Long) {
        val appContext = context.applicationContext
        val entry = pending ?: return
        if (entry.id != id || entry.collapsed) return
        entry.collapsed = true
        HyperLog.d(TAG, "jump island collapse to small, keep ${SMALL_EXPIRE_MILLIS}ms")
        notificationHandler.post {
            postNotification(appContext, entry, SettingsRepository(appContext).readJumpNotificationModeSetting())
        }
    }

    /**
     * 用户点了小岛：重新展开成大岛，并把两段计时重新走一遍。
     *
     * 只有还挂在 [pending] 上的那次跳转才能展开；已经过期的点了不该复活旧链接。
     */
    fun expand(context: Context, id: Long) {
        val appContext = context.applicationContext
        val entry = pending ?: return
        if (entry.id != id || !entry.collapsed) return
        entry.collapsed = false
        HyperLog.d(TAG, "jump island expand on tap")
        handler.removeCallbacks(entry.collapseRunnable)
        handler.removeCallbacks(entry.expireRunnable)
        handler.postDelayed(entry.collapseRunnable, CHOICE_EXPIRE_MILLIS)
        handler.postDelayed(entry.expireRunnable, CHOICE_EXPIRE_MILLIS + SMALL_EXPIRE_MILLIS)
        FocusIslandSlot.holdJump(CHOICE_EXPIRE_MILLIS + SMALL_EXPIRE_MILLIS)
        notificationHandler.post {
            postNotification(appContext, entry, SettingsRepository(appContext).readJumpNotificationModeSetting())
        }
    }

    fun confirm(context: Context, id: Long, selectedUserId: Int? = null, choice: Int = 0) {
        val appContext = context.applicationContext
        val entry = pending
        // 三态分开：没待跳、点到被顶掉的旧岛、正好是要跳的那条
        when (pendingState(entry?.id, id)) {
            PendingState.Empty -> {
                HyperLog.d(TAG, "confirm ignored: jump already expired")
                handler.post { appContext.toast(R.string.toast_jump_expired) }
                return
            }
            PendingState.Stale -> {
                HyperLog.d(TAG, "confirm ignored: superseded by a newer jump")
                handler.post { appContext.toast(R.string.toast_jump_expired) }
                return
            }
            PendingState.Current -> Unit
        }
        if (entry == null) return
        pending = null
        FocusIslandSlot.releaseJump()
        NotificationManagerCompat.from(appContext).cancel(NOTIFICATION_ID)
        handler.removeCallbacks(entry.collapseRunnable)
        handler.removeCallbacks(entry.expireRunnable)
        // 选了次级候选就用那条候选的落点，规则名、包名、结果记录都跟着它走
        val jump = entry.jumpAt(choice)
        // 预加载是按「命中的那条」的链接与目标应用起的解析（url + packageName 都在 Preload 里写死）。
        // 用户改选了别的候选还把它传下去，打开的是 A 的页面、记录写的却是 B——候选页挑 B 进了 A。
        // 所以只有仍走命中那条时才复用这份预加载，其余情况现解析，并把这份没用的取消掉，
        // 免得它继续占着全局唯一的 WebView 池（池子被占着，后面的解析只能退回裸链接）。
        val preload = if (jump === entry.jump) entry.preload else null
        if (jump !== entry.jump) entry.preload?.cancel()
        // 从候选页点一条时没有指定用户，就沿用设置里的「默认分身用户」——
        // 和直接跳转那条路一致。以前这里传空就是主用户，用户明明设了默认分身，
        // 从候选页挑一条却跳进主用户，同一个链接换个入口就换了登录态。
        val userId = resolveLaunchUserId(selectedUserId, selectedClonedAppUserId(appContext))
        HyperLog.d(TAG, "confirm choice=$choice target=${jump.packageName} user=$userId")
        dispatchJump(appContext, jump, entry.clearClipboardAfterJump, entry.sourceText, userId, preload)
    }

    /**
     * 目标应用没有注册这类链接的入口（云取只认剪贴板、不认 https）时：
     * 把 App 拉起来，剪贴板保持原样，让用户在 App 里直接点解析。
     *
     * 记录必须等真的启动完再写：以前是先写「只打开了应用」再去开，App 因为冻结、被卸载、
     * 用户号不对而没起来时，记录里照样写着「已经帮你把应用打开了」，用户翻记录只会觉得
     * 这个 App 在骗人——真正该看的是「没启动起来」，记录页那边也该给「重试」而不是「换浏览器打开」。
     */
    private fun openTargetAppOnly(context: Context, jump: PendingJump.IntentJump, userId: Int?) {
        // 特权模式下 openApp 要 fork 一个 root shell（su）并等它退出，超时上限 5 秒。
        // 这条兜底是从「确认」按钮的回调里直接进来的——那是主线程，等 5 秒就是界面冻住 5 秒。
        AppIoScope.launch {
            HyperLog.d(TAG, "target cannot handle link intent, open app only: target=${jump.packageName}")
            val opened = ActivityLaunchStrategy.openApp(context.applicationContext, jump.packageName, userId)
            // 起来了才算「只打开了应用」；起不来是实打实的失败，理由一并落库
            recordJump(context, jump, launched = opened, openAppOnly = opened)
            handler.post {
                context.toast(if (opened) R.string.toast_jump_open_app_only else R.string.toast_open_target_failed)
            }
        }
    }

    private fun expire(context: Context, id: Long) {
        val entry = pending ?: return
        if (entry.id != id) return
        pending = null
        FocusIslandSlot.releaseJump()
        entry.cancel(context)
        HyperLog.d(TAG, "jump notification expired")
        // 岛/通知到点自己收了，用户一下都没点。这不算失败，但确实是「命中过、没走成」：
        // 以前这种情况一步记录都不留，用户回头只觉得「刚才复制了个链接，好像没反应」。
        // 记成 expired，记录页能看到是哪条链接、命中的哪个 App，并且可以直接再跳一次。
        val jump = entry.jump
        notificationHandler.post {
            runCatching {
                JumpHistoryRepository(context).record(
                    ruleName = jump.title,
                    appLabel = context.packageLabel(jump.packageName),
                    packageName = jump.packageName,
                    link = linkOf(jump),
                    result = JumpResult.EXPIRED,
                    reason = "",
                )
            }.onFailure { HyperLog.w(TAG, "record expired jump failed: ${it.message}") }
        }
    }

    /** 三种跳转各自把「用户实际要去哪儿」取出来，记录和重试都靠它。 */
    private fun linkOf(jump: PendingJump): String = when (jump) {
        is PendingJump.IntentJump -> jump.intent.data?.toString().orEmpty()
        is PendingJump.WebViewJump -> jump.url
        is PendingJump.SystemLinkJump -> jump.url
    }

    private fun launch(
        context: Context,
        jump: PendingJump,
        clearClipboardAfterJump: Boolean,
        sourceText: String,
    ) {
        dispatchJump(context, jump, clearClipboardAfterJump, sourceText, selectedClonedAppUserId(context))
    }

    /**
     * 三种跳转的唯一分发点。
     *
     * 以前这里有两份几乎一样的 `when (jump)`：一份给「没有通知、直接跳」，一份给「点了通知」。
     * 两份各自演化，已经出现过差异——直接跳那条会先查目标 App 在不在该用户下，点击那条不查，
     * 同一个系统链接换个入口行为就不一样。现在只留这一份，两条入口只是把 userId 和
     * 预加载的 WebView 传进来。
     *
     * 结果一律等真正启动完才记账（`onLaunched` 里落库）：提前记会写出「跳转成功」但目标没起来。
     */
    private fun dispatchJump(
        context: Context,
        jump: PendingJump,
        clearClipboardAfterJump: Boolean,
        sourceText: String,
        userId: Int?,
        preload: HeadlessWebViewResolver.Preload? = null,
    ) {
        val onLaunched: (Boolean) -> Unit = { launched -> recordJump(context, jump, launched) }
        when (jump) {
            is PendingJump.IntentJump -> if (ActivityLaunchStrategy.canHandle(context, jump.intent)) {
                launchAfterClipboardClear(context, clearClipboardAfterJump, sourceText, onLaunched) {
                    ActivityLaunchStrategy.launch(context, jump.intent, userId, jump.smallWindow)
                }
            } else {
                // 预检就不过：结果由 openTargetAppOnly 按真实启动情况落库（起来了才是「只打开了应用」）
                openTargetAppOnly(context, jump, userId)
            }
            is PendingJump.WebViewJump -> if (preload != null) {
                preload.continueLaunch(userId = userId, onLaunched = onLaunched)
            } else {
                HeadlessWebViewResolver.resolveAndLaunch(
                    context,
                    jump.url,
                    jump.packageName,
                    clearClipboardAfterJump,
                    userId,
                    onLaunched,
                    sourceText,
                    jump.smallWindow,
                )
            }
            is PendingJump.SystemLinkJump -> launchAfterClipboardClear(
                context,
                clearClipboardAfterJump,
                sourceText,
                onLaunched = onLaunched,
            ) {
                val repository = SystemLinkRepository(context)
                val targetUserId = userId ?: jump.userId
                // 目标 App 在这个用户下没装就别硬跳，直接算没打开
                (jump.packageName.isBlank() || repository.isPackageInstalledForUser(targetUserId, jump.packageName)) &&
                    repository.openLink(targetUserId, jump.url)
            }
        }
    }

    /**
     * 岛上挂着的这条，和这次要提交的是不是同一个落点。
     *
     * 只比地址：同一条分享链接常常以不同包装被写两次剪贴板，落点却是同一个。
     * 末尾斜杠不算区别（`https://a.com/x` 与 `https://a.com/x/` 是同一个页面）。
     */
    private fun isShowingSameTarget(key: String?): Boolean {
        val current = key?.takeIf { it.isNotBlank() } ?: return false
        pending?.let { entry ->
            val shown = targetKey(entry.jump, entry.sourceText)
            if (shown != null && sameTarget(shown, current)) return true
        }
        // 岛上那条可能已经过期/被点掉了（pending 清空），但同一个落点紧跟着又来一次时，
        // 那仍然是「同一次复制」被送了两遍——按时间窗再挡一道。
        if (lastTargetKey != current) return false
        return SystemClock.elapsedRealtime() - lastTargetAt <= SAME_TARGET_WINDOW_MILLIS
    }

    /** 记下这次真的上了岛的落点，供 [isShowingSameTarget] 的时间窗判断用。 */
    private fun rememberTarget(key: String?) {
        lastTargetKey = key
        lastTargetAt = SystemClock.elapsedRealtime()
    }

    /**
     * 这次跳转的「落点指纹」。
     *
     * 优先用落点地址；落点 Intent 不带 data（只按包名拉起 App，或者模板里没拼 URL）时，
     * 退回剪贴板原文里第一个链接——同一段分享文案里的链接和纯链接那一版是同一个地址，
     * 这样「先写纯链接、再写整段文案」两次也能认出是同一件事。
     * 两处都拿不到地址就返回 null：说不清，退回「只比正在显示的那条」，宁可多弹也不吞。
     */
    internal fun targetKey(jump: PendingJump, sourceText: String): String? =
        targetKey(jump.targetUrl, sourceText)

    internal fun targetKey(targetUrl: String?, sourceText: String): String? =
        normalizeTarget(targetUrl) ?: normalizeTarget(firstUrlIn(sourceText))

    /** 文本里第一个 http(s) 链接，取到空白或中文标点为止。 */
    internal fun firstUrlIn(text: String): String? =
        URL_PATTERN.find(text)?.value

    /**
     * 两个落点地址算不算同一条。
     *
     * 空值一律按「说不清」处理：宁可再上一次岛，也别把该弹的吞掉。
     */
    internal fun sameTarget(showing: String?, incoming: String?): Boolean {
        val left = normalizeTarget(showing) ?: return false
        val right = normalizeTarget(incoming) ?: return false
        return left == right
    }

    /**
     * 地址归一：去空白、去 `#` 片段、去末尾斜杠、scheme 与 host 转小写。
     *
     * 夸克那种分享链接带 `#/list/share` 前端路由，同一页面在两次写入里可能一个有片段、
     * 一个没有；scheme/host 的大小写也不该算成两个地址。查询参数保持原样——参数不同
     * 通常就是不同的页面（`?id=1` 和 `?id=2`），不能当同一条吞掉。
     */
    internal fun normalizeTarget(raw: String?): String? {
        val text = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        val withoutFragment = text.substringBefore('#').trimEnd('/')
        val schemeEnd = withoutFragment.indexOf("://")
        if (schemeEnd <= 0) return withoutFragment
        val scheme = withoutFragment.substring(0, schemeEnd).lowercase()
        val rest = withoutFragment.substring(schemeEnd + 3)
        val authorityEnd = rest.indexOfFirst { it == '/' || it == '?' }
        val authority = (if (authorityEnd < 0) rest else rest.substring(0, authorityEnd)).lowercase()
        val tail = if (authorityEnd < 0) "" else rest.substring(authorityEnd)
        return scheme + "://" + authority + tail
    }

    private fun postNotification(context: Context, entry: Entry, mode: JumpNotificationMode) {
        if (pending?.id != entry.id) return
        val collapsed = entry.collapsed && entry.choices.size > 1
        val settingsRepository = SettingsRepository(context)
        val layout = jumpNotificationContent(
            appLabel = context.packageLabel(entry.jump.packageName),
            jumpTitle = entry.jump.title,
            choiceCount = entry.choices.size,
            collapsed = collapsed,
            fallbackTitle = context.getString(R.string.notification_jump_title),
            fallbackText = context.getString(R.string.notification_jump_text),
            moreSuffix = if (entry.choices.size > 1) {
                context.getString(R.string.notification_jump_more, entry.choices.size)
            } else {
                ""
            },
            expireMillis = EXPIRE_MILLIS,
            smallExpireMillis = SMALL_EXPIRE_MILLIS,
            choiceExpireMillis = CHOICE_EXPIRE_MILLIS,
        )
        // 收成小岛时不再挂按钮：小岛上本来也没地方放，留着反而又撑成大岛。
        // 这个判断走 layout.showActions——它原来只被单测读，实现里又各写了一遍同样的条件。
        val actions = if (layout.showActions) jumpActions(context, entry, settingsRepository) else emptyList()
        HyperLog.d(TAG, "jump notification actions target=${entry.jump.packageName} count=${actions.size} collapsed=$collapsed titles=${actions.joinToString { it.title }}")
        if (pending?.id != entry.id) return
        val appIcon = AppIconCache.loadNow(context, entry.jump.packageName)
        // 岛挂着的时候用户把提醒改成「无」：收岛/展开这两个定时回调按更新后的方式重发，
        // 没有渠道就什么都不发，别刚关掉提醒又冒出一条通知。挂着的那条交给过期定时器收走。
        val channelId = channelId(mode) ?: return
        val builder = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(layout.title)
            .setContentText(layout.content)
            // 展开后的正文必须还是这条通知的内容：以前写死成「点击“跳转”以进入应用」，
            // 多候选时按钮上写的是应用名，展开看到的那句等于在教用户点一个不存在的按钮。
            .setStyle(NotificationCompat.BigTextStyle().bigText(layout.content))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setOngoing(true)
            .setAutoCancel(false)
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(layout.windowMillis)
        if (appIcon != null) builder.setLargeIcon(appIcon)
        // Live notification mode: request Android promoted ongoing behavior.
        if (mode == JumpNotificationMode.Live) {
            builder.requestPromotedOngoing()
        }
        actions.forEach { action ->
            builder.addAction(android.R.drawable.ic_menu_view, action.title, action.pendingIntent)
        }
        // 大岛时点正文 = 打开候选页「换一个」；小岛时点正文 = 重新展开大岛；
        // 只有一个目标时点正文就是跳转——不然这条常驻通知点了没反应，和右边的按钮同一个动作却两种结果
        when {
            entry.choices.size > 1 && collapsed ->
                builder.setContentIntent(expandPendingIntent(context, entry.id))
            entry.choices.size > 1 ->
                builder.setContentIntent(choicePendingIntent(context, entry.id))
            else ->
                builder.setContentIntent(confirmPendingIntent(context, entry.id, null, 0))
        }
        val notification = builder
            .build()
            .apply { flags = flags or Notification.FLAG_ONGOING_EVENT }
        // Xiaomi Super Island mode: add MIUI focus extras before notify().
        if (mode == JumpNotificationMode.MiuiIsland) {
            if (collapsed) {
                MiuiSuperIslandNotification.applySmall(
                    context = context,
                    notification = notification,
                    title = layout.title,
                    content = layout.content,
                    packageName = entry.jump.packageName,
                    ticker = context.getString(R.string.action_jump),
                )
            } else {
                MiuiSuperIslandNotification.apply(
                    context = context,
                    notification = notification,
                    title = layout.title,
                    content = layout.content,
                    packageName = entry.jump.packageName,
                    jumpActions = actions,
                    ticker = context.getString(R.string.action_jump),
                    centerTitle = context.getString(R.string.action_jump),
                )
            }
        }
        // Normal notification mode reaches notify() below without live or MIUI extras.
        val notificationManager = NotificationManagerCompat.from(context)
        // 断网会话只在「这条通知第一次出现」时值得走：要 fork 一个 app_process、
        // 等它就绪（最多 1.5 秒）才开始 notify，收岛/展开再走一遍等于把用户正要点的那两个
        // 按钮往后拖。断网窗口本来就是给「首次上岛」用的。
        val shouldBypassMiuiIslandRestriction = shouldStartIslandNetworkBlock(
            mode = mode,
            bypassEnabled = settingsRepository.readMiuiIslandBypassRestriction(),
            alreadyPosted = entry.posted,
        )
        if (shouldBypassMiuiIslandRestriction) {
            MiuiXmsfNetworkBlocker.notifyWithTemporaryBlock(context) {
                notificationManager.notify(NOTIFICATION_ID, notification)
            }
        } else {
            notificationManager.notify(NOTIFICATION_ID, notification)
        }
        entry.posted = true
    }

    /**
     * 岛/通知上的按钮。
     *
     * 分身为优先：主用户还是分身，这个选错了链接等于白跳，而且没有别的地方能改。
     * 没有分身歧义时才轮到候选：两个按钮写目标 App 名（「云取」「115」），比一个
     * 笼统的「跳转」加一个「其他」更省一次点击，也不会让人猜「其他」里有什么。
     */
    private fun jumpActions(
        context: Context,
        entry: Entry,
        settingsRepository: SettingsRepository,
    ): List<JumpAction> {
        val jump = entry.jump
        val detectClonedApp = jump.packageName.isNotBlank() && settingsRepository.readDetectClonedApp()
        // 只有开着分身检测时才去问包管理器：这一步要走 system_server，普通跳转不该为它付时间
        var users = emptyList<Int>()
        var userNames = emptyMap<Int, String>()
        var availableUserIds = emptySet<Int>()
        if (detectClonedApp) {
            val repository = SystemLinkRepository(context)
            val allUsers = repository.readUsers()
            users = allUsers.map { it.id }
            userNames = allUsers.associate { it.id to it.name }
            availableUserIds = users.filter { repository.isPackageInstalledForUser(it, jump.packageName) }.toSet()
        }
        val defaultUserId = (jump as? PendingJump.SystemLinkJump)?.userId ?: 0
        val targets = planJumpActions(
            choices = entry.choices,
            detectClonedApp = detectClonedApp,
            configuredUserId = if (detectClonedApp) {
                // 设置里那个用户可能早被删了：下拉框里 indexOfFirst 找不到它，界面显示成「自动」，
                // 这里要是还按旧号过滤，就会出现「界面说自动、实际只认主用户」。过一道统一口径。
                effectiveConfiguredUserId(
                    settingsRepository.readClonedAppUserId(),
                    users.toSet(),
                    Config.CLONED_APP_USER_AUTO,
                )
            } else {
                Config.CLONED_APP_USER_AUTO
            },
            users = users,
            availableUserIds = availableUserIds,
            defaultUserId = defaultUserId,
            autoUserId = Config.CLONED_APP_USER_AUTO,
        )
        if (detectClonedApp) {
            HyperLog.d(TAG, "cloned app check target=${jump.packageName} users=${availableUserIds.joinToString()} targets=$targets")
        }
        return targets.map { target ->
            when (target) {
                // 按钮上的图标跟着目标应用走：岛上有两个按钮时，用户是「看图标找 App」的，
                // 之前三个分支都用同一枚系统占位图标，等于把这条线索全丢了
                is JumpActionTarget.User -> JumpAction(
                    userActionTitle(context, target.userId, userNames),
                    confirmPendingIntent(context, entry.id, target.userId, 0),
                    jump.packageName,
                )
                is JumpActionTarget.Choice -> JumpAction(
                    candidateLabel(context, entry.choices[target.index], target.index),
                    confirmPendingIntent(context, entry.id, null, target.index),
                    entry.choices[target.index].packageName,
                )
                JumpActionTarget.Plain -> JumpAction(
                    context.getString(R.string.action_jump),
                    confirmPendingIntent(context, entry.id, null, 0),
                    jump.packageName,
                )
            }
        }
    }

    /** 候选按钮上的字：优先目标应用名，拿不到名字就退回规则名，再不行就「跳转」。 */
    private fun candidateLabel(context: Context, jump: PendingJump, index: Int): String {
        val app = context.packageLabel(jump.packageName)
        if (app.isNotBlank()) return app
        if (jump.title.isNotBlank()) return jump.title
        return if (index == 0) context.getString(R.string.action_jump) else context.getString(R.string.action_jump_other)
    }

    private fun userActionTitle(context: Context, userId: Int, userNames: Map<Int, String>): String {
        if (userId == 0) return context.getString(R.string.action_jump_main_user)
        val name = userNames[userId].orEmpty()
            .ifBlank { context.getString(R.string.action_jump_cloned_user) }
        return context.getString(R.string.action_jump_user_format, name, userId)
    }

    /**
     * 设置里配的「默认分身用户」，只在真跳的那一刻解析一次。
     *
     * 以前这里只读一个数字：用户把那个分身删掉之后，设置里还留着旧用户号，之后每次跳转
     * 都往一个不存在的用户里启动——预检过不了、或者启动直接失败，用户只看到「没反应」。
     * 现在会核对这个用户是否还存在，不在了就退回自动，并把设置一起改回去。
     *
     * 校验放在「用」的那一刻，而不是靠首页某处顺手改设置：跳转也可能发生在用户从没打开
     * 过首页的时候，那时候没人替它纠正。
     */
    private fun selectedClonedAppUserId(context: Context): Int? {
        val appContext = context.applicationContext
        val settingsRepository = SettingsRepository(appContext)
        if (!settingsRepository.readDetectClonedApp()) return null
        val configured = settingsRepository.readClonedAppUserId()
        if (configured == Config.CLONED_APP_USER_AUTO) return null
        val existing = runCatching { SystemLinkRepository(appContext).readUsers().map { it.id }.toSet() }
            .getOrDefault(emptySet())
        val resolved = resolveClonedAppUserId(configured, existing)
        if (resolved == null) {
            HyperLog.d(TAG, "configured cloned user $configured is gone, fall back to auto")
            settingsRepository.persistClonedAppUserId(Config.CLONED_APP_USER_AUTO)
        }
        return resolved
    }

    /**
     * 跳转历史：记规则名、落地 App、跳转链接，以及**跳成没跳成**。
     *
     * 以前只记「发起过一次跳转」，失败和成功在记录里长得一模一样，用户回头翻记录
     * 仍然不知道为什么没反应。现在结果和失败原因一起落库，活动记录里直接能看到。
     */
    private fun recordJump(
        context: Context,
        jump: PendingJump,
        launched: Boolean,
        openAppOnly: Boolean = false,
    ) {
        val link = linkOf(jump)
        val outcome = jumpOutcome(launched, openAppOnly)
        val result = outcome.result
        val reason = outcome.reason
        // 落库要读整份记录再整份写回，还要查一次目标应用的显示名：不能留在点击回调（主线程）里。
        // 不走「等清剪贴板」那条路时，onLaunched 是同步回调的，原来就是在主线程做这些。
        notificationHandler.post {
            runCatching {
                JumpHistoryRepository(context).record(
                    ruleName = jump.title,
                    appLabel = context.packageLabel(jump.packageName),
                    packageName = jump.packageName,
                    link = link,
                    result = result,
                    reason = reason,
                )
            }.onFailure { HyperLog.w(TAG, "record jump history failed: ${it.message}") }
            // 活动记录也要知道这次没跳成：那张表的「命中」是发跳转之前就写好的，
            // 只看它的话失败和成功长得一模一样——这一段注释一直这么写，但以前只有跳转历史一侧落了库。
            if (result == JumpResult.FAILED) {
                val appLabel = context.packageLabel(jump.packageName)
                runCatching {
                    EventLogRepository.record(
                        context,
                        EventKind.LaunchFailed,
                        context.getString(R.string.event_detail_matched, jump.title.ifBlank { appLabel }, appLabel),
                        ruleId = jump.ruleId,
                    )
                }.onFailure { HyperLog.w(TAG, "record launch failed event failed: ${it.message}") }
            }
        }
        recordUsage(context, jump, launched && !openAppOnly)
    }

    /**
     * 真跳成功才给规则加一次使用频率。
     *
     * 计数在跳转这一层统一记：直跳、点岛上的按钮、候选页挑一条，三条路最后都落到
     * [recordJump]。以前只在 ClipboardTextHandler 记，走候选那条路永远不计数，
     * 「同层候选按使用频率排序」也就学不到用户在挑哪个。
     */
    private fun recordUsage(context: Context, jump: PendingJump, jumped: Boolean) {
        if (!jumped) return
        val ruleId = jump.ruleId ?: return
        runCatching { RuleUsageStore.record(context, ruleId) }
            .onFailure { HyperLog.w(TAG, "record rule usage failed: ${it.message}") }
    }

    private fun confirmPendingIntent(context: Context, id: Long, userId: Int?, choice: Int = 0): PendingIntent {
        val actionIntent = Intent(context, JumpConfirmReceiver::class.java).apply {
            action = Config.ACTION_CONFIRM_JUMP
            putExtra(Config.EXTRA_PENDING_JUMP_ID, id)
            if (userId != null) putExtra(Config.EXTRA_PENDING_JUMP_USER_ID, userId)
            if (choice != 0) putExtra(Config.EXTRA_PENDING_JUMP_CHOICE, choice)
        }
        val requestCode = (id * 100 + (userId ?: 0) * 10 + choice).toInt()
        return PendingIntent.getBroadcast(
            context,
            requestCode,
            actionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** 小岛的点击：走广播把大岛重新展开，而不是打开页面。 */
    private fun expandPendingIntent(context: Context, id: Long): PendingIntent {
        val actionIntent = Intent(context, JumpConfirmReceiver::class.java).apply {
            action = Config.ACTION_EXPAND_JUMP
            putExtra(Config.EXTRA_PENDING_JUMP_ID, id)
        }
        return PendingIntent.getBroadcast(
            context,
            (id * 100 + 98).toInt(),
            actionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** 候选页入口：点岛体/通知正文时打开，只有真有多条候选才挂上去。 */
    private fun choicePendingIntent(context: Context, id: Long): PendingIntent {
        val actionIntent = Intent(context, JumpChoiceActivity::class.java).apply {
            putExtra(Config.EXTRA_PENDING_JUMP_ID, id)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        return PendingIntent.getActivity(
            context,
            (id * 100 + 99).toInt(),
            actionIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /**
     * 候选页要展示的列表；过期或没有候选时返回空。
     *
     * 会跑 shell（分身那几行），调用方负责放到后台线程：界面第一帧走 [peekBaseChoices]。
     *
     * [id] 是这一页是给哪一次跳转开的：页面开着时又复制了新链接，[pending] 已经换成新的那条，
     * 这时候原来会把这**新链接**的候选摆给旧页面看，点下去 `confirm` 又拿旧 id 比对成
     * 「已过期」——看着有候选、点了说过期。对不上就返回空，让页面显示它已经准备好的空态。
     */
    internal fun peekChoices(context: Context, id: Long = 0L): List<JumpChoiceInfo> {
        val entry = pending ?: return emptyList()
        if (!jumpChoicesMatch(entry.id, id)) return emptyList()
        val appContext = context.applicationContext
        return peekBaseChoices(appContext, entry.id) + cloneChoices(appContext, entry)
    }

    /**
     * 只取内存里那一份候选，一个 shell 都不跑。
     *
     * 分身那几行（[cloneChoices]）要走 root shell：`pm list users` 加每个用户一条 `pm path`，
     * 每条都是一次 `su -c`，最坏几百毫秒。以前整页在 `remember` 里一次算完，等于把这几百
     * 毫秒压在第一帧上——候选页打开那一瞬间就是白的。现在第一帧只画这份，分身行后台补上。
     *
     * 单次读用户和单包安装状态各自有 30 秒缓存，页面开在 30 秒内时后台那一步基本命中缓存，
     * 但缓存一旦过期（复制完隔一会儿才点岛体），那几刀就真的会切在页面上，所以不能赌缓存。
     */
    internal fun peekBaseChoices(context: Context, id: Long = 0L): List<JumpChoiceInfo> {
        val entry = pending ?: return emptyList()
        if (!jumpChoicesMatch(entry.id, id)) return emptyList()
        val appContext = context.applicationContext
        return entry.choices.mapIndexed { index, jump ->
            JumpChoiceInfo(
                index = index,
                title = jump.title,
                appLabel = appContext.packageLabel(jump.packageName),
                packageName = jump.packageName,
            )
        }
    }

    /**
     * 主用户 / 分身。
     *
     * 岛上一共两个按钮的位置，检测到分身时会被「主用户」「分身」占满，候选就没地方站了。
     * 与其把候选藏进「只能靠点岛体才想得起来」的角落，不如在这一页补出分身那几行：
     * 用户点哪一行，就用哪个用户 + 哪条候选，两件事一次选完。
     */
    private fun cloneChoices(context: Context, entry: Entry): List<JumpChoiceInfo> {
        val jump = entry.jump
        if (jump.packageName.isBlank()) return emptyList()
        val settingsRepository = SettingsRepository(context)
        if (!settingsRepository.readDetectClonedApp()) return emptyList()
        val repository = SystemLinkRepository(context)
        val users = repository.readUsers()
        // 与岛上那排按钮读同一个设置、过同一道校验：设置里那个分身被删掉之后，下拉框显示的是
        // 「自动」，这一页也就该按自动处理，而不是按一个已经不存在的用户号把分身行全筛掉。
        val configuredUserId = effectiveConfiguredUserId(
            settingsRepository.readClonedAppUserId(),
            users.map { it.id }.toSet(),
            Config.CLONED_APP_USER_AUTO,
        )
        val candidateUsers = if (configuredUserId == Config.CLONED_APP_USER_AUTO) {
            users
        } else {
            users.filter { it.id == 0 || it.id == configuredUserId }
        }
        val availableUsers = candidateUsers.filter { repository.isPackageInstalledForUser(it.id, jump.packageName) }
        // 判据必须和岛上那排按钮同一套（[needsUserRows] 与 planJumpActions 对齐）：
        // 以前这里是「不唯一就不补行」，可岛上在「只装在一个非默认用户里」时是会给一个
        // 分身按钮的。于是那种机子上从岛点进来能看到分身按钮，从这一页反而选不到那个用户，
        // 点「首选」还会按默认用户启动、落在没装这个 App 的那一边。
        val defaultUserId = (jump as? PendingJump.SystemLinkJump)?.userId ?: 0
        if (!needsUserRows(availableUsers.map { it.id }, defaultUserId)) return emptyList()
        return availableUsers.map { user ->
            JumpChoiceInfo(
                index = 0,
                title = userActionTitle(context, user.id, users.associate { it.id to it.name }),
                appLabel = context.packageLabel(jump.packageName),
                packageName = jump.packageName,
                userId = user.id,
            )
        }
    }

    /** 候选页里选了一条：按序号走同一条确认路径，剪贴板清理、结果记录都不另写一份。 */
    internal fun choose(context: Context, id: Long, index: Int, userId: Int? = null) {
        confirm(context.applicationContext, id, userId, index)
    }

    /**
     * 记录页「重试」：同一个链接再启一次，不再走通知/岛那套。
     *
     * 失败记录里通常只留得下链接和目标包名（规则模板早就不在了），所以这里按系统链接的
     * 口径直接构造浏览 Intent；目标应用不接这类链接就返回 false，别让用户以为点了没反应。
     */
    fun retry(context: Context, link: String, packageName: String): Boolean {
        if (link.isBlank()) return false
        val appContext = context.applicationContext
        val intent = link.toViewIntent(packageName)
        if (!ActivityLaunchStrategy.canHandle(appContext, intent)) return false
        val launched = ActivityLaunchStrategy.launch(appContext, intent, selectedClonedAppUserId(appContext))
        HyperLog.d(TAG, "retry jump link=$link target=$packageName launched=$launched")
        return launched
    }

    /** 上一次跳转的 id，候选页在内存里对不上时用它兜底。 */
    internal fun peekPendingId(): Long = pending?.id ?: 0L

    /**
     * 清空剪贴板（只在它还是「这次触发跳转的那段文本」时清）再跳，跳完把结果交给 [onLaunched]。
     *
     * 不需要清空时直接在后台线程跳，别让「要不要清」这种判断把主线程一起带进去。
     */
    internal fun launchAfterClipboardClear(
        context: Context,
        clearClipboardAfterJump: Boolean,
        expectedText: String,
        onLaunched: (Boolean) -> Unit = {},
        launch: () -> Boolean,
    ) {
        if (!clearClipboardAfterJump) {
            val launched = launch()
            // 清空和写回是互斥的：清空了就不再塞一条回去，否则等于刚擦干净又抹上一道
            if (launched) ClipboardCleanCopy.replaceAfterJump(context, expectedText)
            onLaunched(launched)
            return
        }
        ClipboardClearAfterJump.launchAfterClear(context, expectedText, launch) { launched ->
            // 清空发生在启动之前，启动失败时链接已经被清掉了：把原文放回去，
            // 否则用户在最需要这条链接的时刻反而什么都没有
            if (shouldRestoreClipboardAfterFailure(clearClipboardAfterJump, launched)) {
                val restored = runCatching {
                    AppClipboard.copyVerified(context.applicationContext, expectedText, Config.CLIP_LABEL_TEXT)
                }.getOrDefault(false)
                HyperLog.d(TAG, "jump failed after clipboard clear, restore=$restored")
                // 还原也失败：链接确实没了，得让用户当场知道，否则他只会以为「点了下没反应」
                if (!restored) handler.post { context.toast(R.string.toast_jump_failed_clipboard_cleared) }
            }
            onLaunched(launched)
        }
    }

    private fun createChannel(context: Context, mode: JumpNotificationMode) {
        AppNotificationChannels.ensureForMode(context, mode)
    }

    /** 「不提醒」没有渠道，返回 null；调用方据此直接不发。 */
    private fun channelId(mode: JumpNotificationMode): String? = AppNotificationChannels.idForJumpMode(mode)

    private fun NotificationCompat.Builder.requestPromotedOngoing(): NotificationCompat.Builder {
        runCatching {
            javaClass.getMethod("setRequestPromotedOngoing", Boolean::class.javaPrimitiveType)
                .invoke(this, true)
        }.onFailure {
            extras.putBoolean("android.requestPromotedOngoing", true)
        }
        return this
    }

    /**
     * 「这次跳转到底发不发通知」，三件事都要成立，缺一样就退回直接跳转。
     *
     * 以前只看运行时权限：用户把整个 App 的通知关掉、或者把「跳转提醒」这条渠道调成
     * 「关闭」时，权限依旧是「已允许」，于是往一个不会显示的通知里发岛——岛不出现、
     * 也没人点，pending 到点自己过期，用户看到的只是「复制了一下，什么都没发生」。
     * 这种时候直接跳过去，链接至少能打开。
     */
    private fun canPostJumpNotification(context: Context, mode: JumpNotificationMode): Boolean {
        // 没有渠道就是「不提醒」，不该发
        val channelId = channelId(mode) ?: return false
        val manager = NotificationManagerCompat.from(context)
        val granted = isPermissionGranted(context, Manifest.permission.POST_NOTIFICATIONS)
        // 渠道还没建过时是 null，交给 createChannel 之后正常发
        val importance = runCatching { manager.getNotificationChannel(channelId)?.importance }.getOrNull()
        return canDeliverNotification(
            permissionGranted = granted,
            notificationsEnabled = manager.areNotificationsEnabled(),
            channelImportance = importance,
        )
    }

    private data class Entry(
        val id: Long,
        val jump: PendingJump,
        val clearClipboardAfterJump: Boolean,
        /** 同一条链接的退让候选，按规则顺序排列；空表示只有一条路。 */
        val alternatives: List<PendingJump> = emptyList(),
        /** 触发这次跳转的剪贴板原文：清空剪贴板前拿它比对，内容换了就不清。 */
        val sourceText: String = "",
        var preload: HeadlessWebViewResolver.Preload? = null,
        var expireRunnable: Runnable = Runnable {},
        var collapseRunnable: Runnable = Runnable {},
        /** 大岛 8 秒到点后收成小岛；点小岛可再展开，展开后清零。 */
        var collapsed: Boolean = false,
        /** 这条通知已经真正发出去过一次；收岛/展开只是更新同一条，不再重走断网会话。 */
        var posted: Boolean = false,
    ) {
        /** 0 是命中的那条规则，1 起是候选；最多 MAX_CHOICES 条。 */
        val choices: List<PendingJump>
            get() = (listOf(jump) + alternatives).take(MAX_CHOICES)

        /** 越界一律回到命中的那条：按钮序号和实际候选对不上时，别把用户扔到空处。 */
        fun jumpAt(index: Int): PendingJump = choices.getOrElse(index) { jump }

        fun cancel(context: Context) {
            handler.removeCallbacks(collapseRunnable)
            handler.removeCallbacks(expireRunnable)
            preload?.cancel()
            // 被新一条顶掉时这里也会走：先让出焦点位，新的那条随即重新占上
            FocusIslandSlot.releaseJump()
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }
    }

    data class JumpAction(
        val title: String,
        val pendingIntent: PendingIntent,
        /** 这个按钮会把内容送进哪个 App；岛上按它取图标，空串则退回落点自己的图标。 */
        val packageName: String = "",
    )

    /** 候选页展示用的一条；不直接暴露 PendingJump，省得 UI 层碰到 Intent。 */
    data class JumpChoiceInfo(
        val index: Int,
        /** 命中的规则名；分身行里是「主用户」「分身名（user 5）」。 */
        val title: String,
        /** 目标应用名，主标题用。 */
        val appLabel: String,
        val packageName: String,
        /** 分身行才有：用哪个系统用户启动。 */
        val userId: Int? = null,
    )
}

/** 一条跳转记录该写什么结果、什么理由；抽成纯函数，语义有单测兜着。 */
internal data class JumpOutcome(val result: String, val reason: String)

internal fun jumpOutcome(launched: Boolean, openAppOnly: Boolean): JumpOutcome = when {
    openAppOnly -> JumpOutcome(JumpResult.OPEN_APP_ONLY, JumpResult.REASON_TARGET_REJECTS)
    launched -> JumpOutcome(JumpResult.OK, "")
    else -> JumpOutcome(JumpResult.FAILED, JumpResult.REASON_LAUNCH_FAILED)
}

/**
 * 候选页手上那条（[requestedId]）是不是现在挂着的那条（[pendingId]）。
 *
 * 0 表示「页面没带 id」：旧版本的通知点进来、或者页面自己兜底去问当前那条，
 * 这种没有指定对象的情况按放行处理，行为和以前一致。
 */
internal fun jumpChoicesMatch(pendingId: Long?, requestedId: Long): Boolean = when {
    pendingId == null -> false
    requestedId == 0L -> true
    else -> pendingId == requestedId
}

/** 点按钮时的三种情形：没有待跳的、点到被顶掉的旧岛、正好是当前这条。 */
internal enum class PendingState { Empty, Stale, Current }

internal fun pendingState(pendingId: Long?, requestedId: Long): PendingState = when {
    pendingId == null -> PendingState.Empty
    pendingId == requestedId -> PendingState.Current
    else -> PendingState.Stale
}

/** 点哪条就用哪个用户：按钮/候选页显式指定的优先，否则用设置里的默认分身用户。 */
internal fun resolveLaunchUserId(requested: Int?, configured: Int?): Int? = requested ?: configured

/**
 * 设置里配的默认分身用户还能不能用。
 *
 * - `AUTO`：没有指定，交给调用方按「全部用户」处理
 * - `0`：主用户，永远存在，保持原来的启动路径（显式用户号）
 * - 其它：不在系统用户列表里就是被删了，退回「没有指定」，别拿着旧用户号硬跳
 */
internal fun resolveClonedAppUserId(configured: Int, existingUserIds: Set<Int>): Int? = when {
    configured == Config.CLONED_APP_USER_AUTO -> null
    configured == 0 -> 0
    configured in existingUserIds -> configured
    else -> null
}

/**
 * 拿设置里那个「双开用户」去筛用户之前，先按用户表核一遍。
 *
 * 设置页那个下拉框是从当前用户表拼出来的：配过的分身被删掉之后 `indexOfFirst` 找不到它，
 * 界面就退回显示「自动」。可跳转那两条路（岛上的按钮、候选页的分身行）以前还在用读到的
 * 旧用户号过滤，于是界面说「自动」、实际只认主用户——分身按钮和分身行一起消失，用户只
 * 觉得「开了检测却选不到分身」。
 *
 * 旧号不在用户表里就当没设置过（退回 [auto]），和下拉框显示的口径对齐。真要用某个分身时
 * 设置页会重新写一遍，不靠这条遗留值。
 */
internal fun effectiveConfiguredUserId(
    configured: Int,
    existingUserIds: Set<Int>,
    auto: Int,
): Int = if (configured == auto) auto else (resolveClonedAppUserId(configured, existingUserIds) ?: auto)
