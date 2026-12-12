package io.github.hypercopy.clipboard.jump

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.app.Notification
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.hypercopy.AppIconCache
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.clipboard.privileged.ActivityLaunchStrategy
import io.github.hypercopy.clipboard.privileged.MiuiXmsfNetworkBlocker
import io.github.hypercopy.clipboard.monitor.ClipboardFocusRequester
import io.github.hypercopy.data.history.JumpHistoryRepository
import io.github.hypercopy.data.history.JumpResult
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.data.systemlink.AndroidUser
import io.github.hypercopy.data.systemlink.SystemLinkRepository
import io.github.hypercopy.notify.AppNotificationChannels
import io.github.hypercopy.ui.activities.JumpChoiceActivity
import io.github.hypercopy.ui.framework.toast
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.TimeUnit

object PendingJumpCoordinator {
    private const val TAG = "HyperCopy"
    private const val NORMAL_CHANNEL_ID = "hypercopy_jump_normal"
    private const val LIVE_CHANNEL_ID = "hypercopy_jump_live"
    private const val MIUI_ISLAND_CHANNEL_ID = "hypercopy_jump_miui_island"
    private const val NOTIFICATION_ID = 2001
    private const val EXPIRE_MILLIS = 5_000L

    /** 有候选可挑时窗口放宽到 8 秒：够看清两个按钮，又不至于在状态栏赖着不走。 */
    private const val CHOICE_EXPIRE_MILLIS = 8_000L

    /** 8 秒没动就收成小岛，小岛再留这么久；仍没点就彻底消失。 */
    private const val SMALL_EXPIRE_MILLIS = 5_000L

    /** 候选页最多列这么多条，和规则侧 resolveRuleCandidates 的上限保持一致。 */
    private const val MAX_CHOICES = 3
    private const val TRIGGER_AUTO = "auto"
    private const val TRIGGER_CONFIRMED = "confirm"
    private const val CLIPBOARD_CLEAR_TIMEOUT_MILLIS = 500L
    private const val SHIZUKU_FOREGROUND_CLEAR_TIMEOUT_MILLIS = 1_200L
    private val handler = Handler(Looper.getMainLooper())
    // 两个工作线程改为懒创建：默认「直接跳转」模式根本用不到它们，不必一进程就占两个线程
    private val clipboardClearHandler by lazy {
        Handler(HandlerThread("HyperCopyClipboardClear").apply { start() }.looper)
    }
    private val notificationHandler by lazy {
        Handler(HandlerThread("HyperCopyJumpNotification").apply { start() }.looper)
    }
    private val nextId = AtomicLong(1L)
    @Volatile
    private var pending: Entry? = null
    fun submit(
        context: Context,
        jump: PendingJump,
        clearClipboardAfterJump: Boolean = false,
        alternatives: List<PendingJump> = emptyList(),
    ) {
        val appContext = context.applicationContext
        val notificationMode = SettingsRepository(appContext).readJumpNotificationMode()
        if (notificationMode == Config.JUMP_NOTIFICATION_MODE_NONE) {
            launch(appContext, jump, clearClipboardAfterJump)
            return
        }
        if (!canPostNotification(appContext)) {
            HyperLog.d(TAG, "jump notification permission missing, launch directly")
            launch(appContext, jump, clearClipboardAfterJump)
            return
        }

        val id = nextId.getAndIncrement()
        val entry = Entry(id, jump, clearClipboardAfterJump, alternatives = alternatives)
        entry.expireRunnable = Runnable { expire(appContext, id) }
        entry.collapseRunnable = Runnable { collapseToSmallIsland(appContext, id) }
        pending?.cancel(appContext)
        pending = entry
        createChannel(appContext, notificationMode)
        notificationHandler.post { postNotification(appContext, entry, notificationMode) }
        if (jump is PendingJump.WebViewJump) {
            entry.preload = HeadlessWebViewResolver.preload(
                appContext,
                jump.url,
                jump.packageName,
                clearClipboardAfterJump,
            )
        }
        // 三段时限：
        // 单候选 —— 5 秒，老样子。
        // 多候选 + 超级岛 —— 大岛 8 秒（两个按钮），到点收成小岛，小岛再留 5 秒，没点就消失。
        // 多候选 + 普通/实时通知 —— 没有「小岛」这回事，就按 8 秒结束。
        if (alternatives.isEmpty()) {
            handler.postDelayed(entry.expireRunnable, EXPIRE_MILLIS)
        } else if (notificationMode == Config.JUMP_NOTIFICATION_MODE_MIUI_ISLAND) {
            handler.postDelayed(entry.collapseRunnable, CHOICE_EXPIRE_MILLIS)
            handler.postDelayed(entry.expireRunnable, CHOICE_EXPIRE_MILLIS + SMALL_EXPIRE_MILLIS)
        } else {
            handler.postDelayed(entry.expireRunnable, CHOICE_EXPIRE_MILLIS)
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
        val mode = SettingsRepository(appContext).readJumpNotificationMode()
        notificationHandler.post { postNotification(appContext, entry, mode) }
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
        val mode = SettingsRepository(appContext).readJumpNotificationMode()
        notificationHandler.post { postNotification(appContext, entry, mode) }
    }

    fun confirm(context: Context, id: Long, selectedUserId: Int? = null, choice: Int = 0) {
        val appContext = context.applicationContext
        val entry = pending
        if (entry == null) {
            // 通知/岛过期后再点按钮以前是直接 return，看着就是「按钮没反应」
            HyperLog.d(TAG, "confirm ignored: jump already expired")
            handler.post { appContext.toast(R.string.toast_jump_expired) }
            return
        }
        if (entry.id != id) return
        pending = null
        NotificationManagerCompat.from(appContext).cancel(NOTIFICATION_ID)
        handler.removeCallbacks(entry.collapseRunnable)
        handler.removeCallbacks(entry.expireRunnable)
        // 选了次级候选就用那条候选的落点，规则名、包名、结果记录都跟着它走
        val jump = entry.jumpAt(choice)
        HyperLog.d(TAG, "confirm choice=$choice target=${jump.packageName}")
        when (jump) {
            is PendingJump.IntentJump -> if (ActivityLaunchStrategy.canHandle(appContext, jump.intent)) {
                var launched = false
                launchAfterClipboardClear(appContext, entry.clearClipboardAfterJump) {
                    launched = ActivityLaunchStrategy.launch(appContext, jump.intent, selectedUserId)
                }
                recordJump(appContext, jump, TRIGGER_CONFIRMED, launched)
            } else {
                // 预检就不过：结果不是「跳过去了」，记成「只打开了应用」，理由一并落库
                recordJump(appContext, jump, TRIGGER_CONFIRMED, launched = false, openAppOnly = true)
                openTargetAppOnly(appContext, jump, selectedUserId)
            }
            is PendingJump.WebViewJump -> {
                recordJump(appContext, jump, TRIGGER_CONFIRMED, launched = true)
                entry.preload?.continueLaunch(appContext, selectedUserId)
                    ?: HeadlessWebViewResolver.resolveAndLaunch(appContext, jump.url, jump.packageName, entry.clearClipboardAfterJump, selectedUserId)
            }
            is PendingJump.SystemLinkJump -> {
                var opened = false
                launchAfterClipboardClear(appContext, entry.clearClipboardAfterJump) {
                    opened = SystemLinkRepository(appContext).openLink(selectedUserId ?: jump.userId, jump.url)
                }
                recordJump(appContext, jump, TRIGGER_CONFIRMED, launched = opened)
            }
        }
    }

    /**
     * 目标应用没有注册这类链接的入口（云取只认剪贴板、不认 https）时：
     * 把 App 拉起来，剪贴板保持原样，让用户在 App 里直接点解析。
     */
    private fun openTargetAppOnly(context: Context, jump: PendingJump.IntentJump, userId: Int?) {
        HyperLog.d(TAG, "target cannot handle link intent, open app only: target=${jump.packageName}")
        val opened = ActivityLaunchStrategy.openApp(context, jump.packageName, userId)
        handler.post {
            context.toast(if (opened) R.string.toast_jump_open_app_only else R.string.toast_open_target_failed)
        }
    }

    private fun expire(context: Context, id: Long) {
        val entry = pending ?: return
        if (entry.id != id) return
        pending = null
        entry.cancel(context)
        HyperLog.d(TAG, "jump notification expired")
    }

    private fun launch(context: Context, jump: PendingJump, clearClipboardAfterJump: Boolean) {
        val configuredUserId = selectedClonedAppUserId(context)
        when (jump) {
            is PendingJump.IntentJump -> if (ActivityLaunchStrategy.canHandle(context, jump.intent)) {
                var launched = false
                launchAfterClipboardClear(context, clearClipboardAfterJump) {
                    launched = ActivityLaunchStrategy.launch(context, jump.intent, configuredUserId)
                }
                recordJump(context, jump, TRIGGER_AUTO, launched)
            } else {
                recordJump(context, jump, TRIGGER_AUTO, launched = false, openAppOnly = true)
                openTargetAppOnly(context, jump, configuredUserId)
            }
            is PendingJump.WebViewJump -> {
                recordJump(context, jump, TRIGGER_AUTO, launched = true)
                HeadlessWebViewResolver.resolveAndLaunch(
                    context,
                    jump.url,
                    jump.packageName,
                    clearClipboardAfterJump,
                    configuredUserId,
                )
            }
            is PendingJump.SystemLinkJump -> {
                var opened = false
                launchAfterClipboardClear(context, clearClipboardAfterJump) {
                    val repository = SystemLinkRepository(context)
                    val userId = configuredUserId ?: jump.userId
                    if (jump.packageName.isBlank() || repository.isPackageInstalledForUser(userId, jump.packageName)) {
                        opened = repository.openLink(userId, jump.url)
                    }
                }
                recordJump(context, jump, TRIGGER_AUTO, launched = opened)
            }
        }
    }

    private fun postNotification(context: Context, entry: Entry, notificationMode: String) {
        if (pending?.id != entry.id) return
        val collapsed = entry.collapsed && entry.choices.size > 1
        // 收成小岛时不再挂按钮：小岛上本来也没地方放，留着反而又撑成大岛
        val actions = if (collapsed) emptyList() else jumpActions(context, entry)
        HyperLog.d(TAG, "jump notification actions target=${entry.jump.packageName} count=${actions.size} collapsed=$collapsed titles=${actions.joinToString { it.title }}")
        if (pending?.id != entry.id) return
        val title = appLabel(context, entry.jump.packageName).ifBlank { context.getString(R.string.notification_jump_title) }
        val content = entry.jump.title.ifBlank { context.getString(R.string.notification_jump_text) }
        val appIcon = AppIconCache.loadNow(context, entry.jump.packageName)
        // 通知自己的超时也要跟着阶段走：小岛只留 5 秒，大岛留 8 秒（单候选还是 5 秒）。
        // 多留 1 秒余量：收成小岛/展开都是重新发同一条通知，别让系统抢在重发前把它撤掉闪一下。
        val window = when {
            collapsed -> SMALL_EXPIRE_MILLIS + 1_000L
            entry.choices.size > 1 -> CHOICE_EXPIRE_MILLIS + 1_000L
            else -> EXPIRE_MILLIS
        }
        val builder = NotificationCompat.Builder(context, channelId(notificationMode))
            .setSmallIcon(android.R.drawable.ic_menu_upload)
            .setContentTitle(title)
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(context.getString(R.string.notification_jump_text)))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setOngoing(true)
            .setAutoCancel(false)
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setTimeoutAfter(window)
        if (appIcon != null) builder.setLargeIcon(appIcon)
        // Live notification mode: request Android promoted ongoing behavior.
        if (notificationMode == Config.JUMP_NOTIFICATION_MODE_LIVE) {
            builder.requestPromotedOngoing()
        }
        actions.forEach { action ->
            builder.addAction(android.R.drawable.ic_menu_view, action.title, action.pendingIntent)
        }
        // 大岛时点正文 = 打开候选页「换一个」；小岛时点正文 = 重新展开大岛
        if (entry.choices.size > 1) {
            builder.setContentIntent(
                if (collapsed) expandPendingIntent(context, entry.id) else choicePendingIntent(context, entry.id),
            )
        }
        val notification = builder
            .build()
            .apply { flags = flags or Notification.FLAG_ONGOING_EVENT }
        // Xiaomi Super Island mode: add MIUI focus extras before notify().
        if (notificationMode == Config.JUMP_NOTIFICATION_MODE_MIUI_ISLAND) {
            if (collapsed) {
                MiuiSuperIslandNotification.applySmall(
                    context = context,
                    notification = notification,
                    title = title,
                    content = content,
                    packageName = entry.jump.packageName,
                    ticker = context.getString(R.string.action_jump),
                )
            } else {
                MiuiSuperIslandNotification.apply(
                    context = context,
                    notification = notification,
                    title = title,
                    content = content,
                    packageName = entry.jump.packageName,
                    jumpActions = actions,
                    ticker = context.getString(R.string.action_jump),
                    centerTitle = context.getString(R.string.action_jump),
                )
            }
        }
        // Normal notification mode reaches notify() below without live or MIUI extras.
        val notificationManager = NotificationManagerCompat.from(context)
        val settingsRepository = SettingsRepository(context)
        val shouldBypassMiuiIslandRestriction = notificationMode == Config.JUMP_NOTIFICATION_MODE_MIUI_ISLAND &&
            settingsRepository.isShizukuMode() &&
            settingsRepository.readMiuiIslandBypassRestriction()
        if (shouldBypassMiuiIslandRestriction) {
            MiuiXmsfNetworkBlocker.notifyWithTemporaryBlock(context) {
                notificationManager.notify(NOTIFICATION_ID, notification)
            }
        } else {
            notificationManager.notify(NOTIFICATION_ID, notification)
        }
    }

    /**
     * 岛/通知上的按钮。
     *
     * 分身为优先：主用户还是分身，这个选错了链接等于白跳，而且没有别的地方能改。
     * 没有分身歧义时才轮到候选：两个按钮写目标 App 名（「云取」「115」），比一个
     * 笼统的「跳转」加一个「其他」更省一次点击，也不会让人猜「其他」里有什么。
     */
    private fun jumpActions(context: Context, entry: Entry): List<JumpAction> {
        val jump = entry.jump
        val settingsRepository = SettingsRepository(context)
        if (jump.packageName.isNotBlank() && settingsRepository.readDetectClonedApp()) {
            val repository = SystemLinkRepository(context)
            val configuredUserId = settingsRepository.readClonedAppUserId()
            val users = repository.readUsers()
            val candidateUsers = if (configuredUserId == Config.CLONED_APP_USER_AUTO) {
                users
            } else {
                users.filter { it.id == 0 || it.id == configuredUserId }
            }
            val availableUsers = candidateUsers.filter { user ->
                repository.isPackageInstalledForUser(user.id, jump.packageName)
            }
            HyperLog.d(TAG, "cloned app check target=${jump.packageName} users=${availableUsers.joinToString { it.id.toString() }}")
            if (availableUsers.size > 1) {
                return availableUsers.map { user ->
                    JumpAction(userActionTitle(context, user.id, users), confirmPendingIntent(context, entry.id, user.id, 0))
                }
            }
            val defaultUserId = (jump as? PendingJump.SystemLinkJump)?.userId ?: 0
            if (availableUsers.size == 1 && availableUsers.first().id != defaultUserId) {
                return listOf(JumpAction(context.getString(R.string.action_jump), confirmPendingIntent(context, entry.id, availableUsers.first().id, 0)))
            }
        }
        // 两个按钮的上限是小米岛的限制（textButton 只吃两项），候选也只取两条
        val choices = entry.choices.take(2)
        if (choices.size > 1) {
            return choices.mapIndexed { index, choice ->
                JumpAction(candidateLabel(context, choice, index), confirmPendingIntent(context, entry.id, null, index))
            }
        }
        return listOf(JumpAction(context.getString(R.string.action_jump), confirmPendingIntent(context, entry.id, null, 0)))
    }

        /** 候选按钮上的字：优先目标应用名，拿不到名字就退回规则名，再不行就「跳转」。 */
    private fun candidateLabel(context: Context, jump: PendingJump, index: Int): String {
            val app = appLabel(context, jump.packageName)
        if (app.isNotBlank()) return app
        if (jump.title.isNotBlank()) return jump.title
        return if (index == 0) context.getString(R.string.action_jump) else context.getString(R.string.action_jump_other)
        }

    private fun userActionTitle(context: Context, userId: Int, users: List<AndroidUser>): String {
        if (userId == 0) return context.getString(R.string.action_jump_main_user)
        val name = users.firstOrNull { it.id == userId }?.name.orEmpty()
            .ifBlank { context.getString(R.string.action_jump_cloned_user) }
        return context.getString(R.string.action_jump_user_format, name, userId)
    }

    private fun selectedClonedAppUserId(context: Context): Int? {
        val settingsRepository = SettingsRepository(context.applicationContext)
        if (!settingsRepository.readDetectClonedApp()) return null
        return settingsRepository.readClonedAppUserId().takeIf { it != Config.CLONED_APP_USER_AUTO }
    }

    private fun appLabel(context: Context, packageName: String): String {
        if (packageName.isBlank()) return ""
        return runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)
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
        trigger: String,
        launched: Boolean,
        openAppOnly: Boolean = false,
    ) {
        val link = when (jump) {
            is PendingJump.IntentJump -> jump.intent.data?.toString().orEmpty()
            is PendingJump.WebViewJump -> jump.url
            is PendingJump.SystemLinkJump -> jump.url
        }
        val result = when {
            openAppOnly -> JumpResult.OPEN_APP_ONLY
            launched -> JumpResult.OK
            else -> JumpResult.FAILED
        }
        val reason = when {
            openAppOnly -> JumpResult.REASON_TARGET_REJECTS
            launched -> ""
            else -> JumpResult.REASON_LAUNCH_FAILED
        }
        runCatching {
            JumpHistoryRepository(context).record(
                ruleName = jump.title,
                appLabel = appLabel(context, jump.packageName),
                packageName = jump.packageName,
                link = link,
                trigger = trigger,
                result = result,
                reason = reason,
            )
        }.onFailure { HyperLog.w(TAG, "record jump history failed: ${it.message}") }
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

    /** 候选页要展示的列表；过期或没有候选时返回空。 */
    internal fun peekChoices(context: Context): List<JumpChoiceInfo> {
        val entry = pending ?: return emptyList()
        val appContext = context.applicationContext
        return entry.choices.mapIndexed { index, jump ->
            JumpChoiceInfo(
                index = index,
                title = jump.title,
                appLabel = appLabel(appContext, jump.packageName),
                packageName = jump.packageName,
            )
        }
    }

    /** 候选页里选了一条：按序号走同一条确认路径，剪贴板清理、结果记录都不另写一份。 */
    internal fun choose(context: Context, id: Long, index: Int) {
        confirm(context.applicationContext, id, null, index)
    }

    /** 上一次跳转的 id，候选页在内存里对不上时用它兜底。 */
    internal fun peekPendingId(): Long = pending?.id ?: 0L

    internal fun clearClipboardIfNeeded(context: Context, clearClipboardAfterJump: Boolean) {
        if (!clearClipboardAfterJump) return
        if (clearClipboardByLsposed(context)) return
        writeEmptyClipboardByApp(context)
    }

    internal fun launchAfterClipboardClear(context: Context, clearClipboardAfterJump: Boolean, launch: () -> Unit) {
        if (!clearClipboardAfterJump) {
            launch()
            return
        }
        if (clearClipboardByLsposed(context)) {
            launch()
            return
        }
        if (launchAfterShizukuForegroundClear(context, launch)) return
        clearClipboardIfNeeded(context, clearClipboardAfterJump)
        launch()
    }

    private fun clearClipboardByLsposed(context: Context): Boolean {
        if (SettingsRepository(context.applicationContext).readClipboardMonitorMode() != Config.CLIPBOARD_MONITOR_MODE_LSPOSED) return false
        val latch = CountDownLatch(1)
        var cleared = false
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                cleared = resultCode == android.app.Activity.RESULT_OK
                latch.countDown()
            }
        }
        return runCatching {
            context.applicationContext.sendOrderedBroadcast(
                Intent(Config.ACTION_CLEAR_CLIPBOARD)
                    .setPackage("android")
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
                Config.PERMISSION_CLEAR_CLIPBOARD,
                receiver,
                clipboardClearHandler,
                android.app.Activity.RESULT_CANCELED,
                null,
                null,
            )
            latch.await(CLIPBOARD_CLEAR_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
            if (cleared) HyperLog.d(TAG, "clipboard cleared by LSPosed") else HyperLog.d(TAG, "LSPosed clipboard clear did not complete")
            cleared
        }.getOrElse { throwable ->
            HyperLog.d(TAG, "LSPosed clipboard clear exception", throwable)
            false
        }
    }

    private fun launchAfterShizukuForegroundClear(context: Context, launch: () -> Unit): Boolean {
        if (!SettingsRepository(context.applicationContext).isShizukuMode()) return false
        var completed = false
        val token = ClipboardFocusRequester.requestClear(context.applicationContext) { success ->
            if (completed) return@requestClear
            completed = true
            if (success) {
                HyperLog.d(TAG, "clipboard replaced with empty text by Shizuku foreground")
            } else {
                writeEmptyClipboardByApp(context)
            }
            launch()
        } ?: return false
        handler.postDelayed({
            if (completed) return@postDelayed
            completed = true
            ClipboardFocusRequester.cancelClearToken(token)
            HyperLog.d(TAG, "Shizuku foreground clipboard clear timed out")
            writeEmptyClipboardByApp(context)
            launch()
        }, SHIZUKU_FOREGROUND_CLEAR_TIMEOUT_MILLIS)
        return true
    }

    private fun writeEmptyClipboardByApp(context: Context) {
        AppClipboard.clear(context)
        HyperLog.d(TAG, "clipboard replaced with empty text by app")
    }

    private fun createChannel(context: Context, notificationMode: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        AppNotificationChannels.ensure(context, channelId(notificationMode))
    }

    private fun channelId(notificationMode: String): String = AppNotificationChannels.idForJumpMode(notificationMode)

    private fun NotificationCompat.Builder.requestPromotedOngoing(): NotificationCompat.Builder {
        runCatching {
            javaClass.getMethod("setRequestPromotedOngoing", Boolean::class.javaPrimitiveType)
                .invoke(this, true)
        }.onFailure {
            extras.putBoolean("android.requestPromotedOngoing", true)
        }
        return this
    }

    private fun canPostNotification(context: Context): Boolean {
        return Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }

    private data class Entry(
        val id: Long,
        val jump: PendingJump,
        val clearClipboardAfterJump: Boolean,
        /** 同一条链接的退让候选，按规则顺序排列；空表示只有一条路。 */
        val alternatives: List<PendingJump> = emptyList(),
        var preload: HeadlessWebViewResolver.Preload? = null,
        var expireRunnable: Runnable = Runnable {},
        var collapseRunnable: Runnable = Runnable {},
        /** 大岛 8 秒到点后收成小岛；点小岛可再展开，展开后清零。 */
        var collapsed: Boolean = false,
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
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }
    }

    data class JumpAction(
        val title: String,
        val pendingIntent: PendingIntent,
    )

    /** 候选页展示用的一条；不直接暴露 PendingJump，省得 UI 层碰到 Intent。 */
    data class JumpChoiceInfo(
        val index: Int,
        /** 命中的规则名，副标题用。 */
        val title: String,
        /** 目标应用名，主标题用。 */
        val appLabel: String,
        val packageName: String,
    )
}
