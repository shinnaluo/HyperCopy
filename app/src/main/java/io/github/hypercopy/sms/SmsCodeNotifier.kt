package io.github.hypercopy.sms

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.privileged.MiuiXmsfNetworkBlocker
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.notify.AppNotificationChannels
import io.github.hypercopy.notify.FocusIslandSlot
import java.util.concurrent.atomic.AtomicLong

/**
 * 没填进去时弹一条通知：验证码放在标题里，动作是「填入」。
 *
 * 通知只是提示，不承担复制职责——复制在 [SmsCodeDispatcher] 里已经做完了。
 * 已经自动填进输入框的短信不弹这条：用户能直接在输入框里看到码，多一条横幅只会
 * 跟着短信应用那条一起把输入框挡住。
 *
 * 没开「写入剪贴板」时（[island]），这条通知会额外挂上小米超级岛的焦点通知参数：
 * 岛展开就是验证码，右侧按钮负责复制——这就是不开剪贴板时的替代路径。
 */
object SmsCodeNotifier {
    const val NOTIFICATION_ID = 1201
    private const val TAG = "HyperCopy"
    private const val FOCUS_PARAM = "miui.focus.param"

    /**
     * 这台机器上第三方焦点通知会不会被 xmsf 拦。
     *
     * `null` 还没测过：第一条验证码发出去后看系统有没有保留 `miui.focus.param`，
     * 据此决定以后要不要走断网绕过。免得每条验证码都拉起一次 app_process、断一次网。
     */
    @Volatile
    private var islandNeedsBypass: Boolean? = null

    /** 给诊断页看：null = 还没测过，true = 会被拦（要走断网绕过），false = 正常。 */
    fun islandProbeState(): Boolean? = islandNeedsBypass

    /** 探测要等 350ms，放主线程会把广播接收卡住，这里单独开一条守护线程。 */
    private val probeExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "HyperCopyIslandProbe").apply { isDaemon = true }
    }

    /** 等你让位用的延时线程：跳转岛还在的时候，验证码岛先排队。 */
    private val deferThread by lazy {
        Handler(HandlerThread("HyperCopyIslandQueue").apply { start() }.looper)
    }

    /** 每条验证码一个序号：排队期间又来了一条新的，旧的那条就别再冒头。 */
    private val showSeq = AtomicLong(0L)

    /**
     * 现在挂在 [NOTIFICATION_ID] 上的是哪一条码。
     *
     * 通知只有一个 id，短信和邮件共用：填入成功时如果无脑 `cancel`，撤掉的可能根本不是
     * 刚刚这条——两个站点几秒内各发一条码，B 填进去了，撤走的却是还没用的 A。
     * 记着是谁在挂，撤之前比一下。
     */
    @Volatile
    private var postedCode: String = ""

    /**
     * 最多等这么久：跳转岛最长 13 秒（大岛 8 + 小岛 5），再久就该先让用户看到码了。
     *
     * 上限要给 [ISLAND_DEFER_GUARD_MILLIS] 留出余量。原来写的是 13 秒整，而实际排的延时要
     * 加 250ms 余量、再被这个上限截断——于是「跳转岛带候选（占满 13 秒）」这种最常见的情况下，
     * 闹钟必然提前 250ms 醒来，一看还在占位就退化成普通通知，验证码岛永远轮不到。
     */
    private const val MAX_ISLAND_DEFER_MILLIS = 20_000L

    private const val ISLAND_DEFER_GUARD_MILLIS = 250L

    /**
     * @param company 短信签名（`【淘宝】` 里的「淘宝」），有就优先显示它，比 1069 开头的号码好认。
     * @param clipboardWritten 这次有没有真把码写进剪贴板；关掉写剪贴板时文案不能再写「已复制」。
     * @param channel 短信和邮箱各走一个渠道：用户可能只想静音其中一边。
     */
    fun show(
        context: Context,
        code: String,
        sender: String,
        company: String = "",
        notifyMinutes: Int = Config.DEFAULT_SMS_CODE_NOTIFY_MINUTES,
        island: Boolean = false,
        clipboardWritten: Boolean = true,
        channel: String = AppNotificationChannels.SMS_CODE,
    ) {
        AppNotificationChannels.ensure(context, channel)
        // 这条走到最后一定会 post 一次（带岛样式或不带），先记下现在挂的是哪条码
        postedCode = code
        val source = company.ifBlank { sender }
        val text = when {
            source.isBlank() && clipboardWritten -> context.getString(R.string.sms_code_notification_text)
            source.isBlank() -> context.getString(R.string.sms_code_notification_text_plain)
            clipboardWritten -> context.getString(R.string.sms_code_notification_text_from, source)
            else -> context.getString(R.string.sms_code_notification_text_from_plain, source)
        }
        val title = context.getString(R.string.sms_code_notification_title, code)
        val fillIntent = Intent(context, SmsCodeFillReceiver::class.java)
            .setAction(Config.ACTION_SMS_CODE_FILL)
            .putExtra(Config.EXTRA_SMS_CODE, code)
        val fillPendingIntent = PendingIntent.getBroadcast(
            context,
            code.hashCode(),
            fillIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        // 点通知本体只复制、不键入：这时用户可能停在任何页面，打字会落错地方
        val copyIntent = Intent(context, SmsCodeFillReceiver::class.java)
            .setAction(Config.ACTION_SMS_CODE_FILL)
            .putExtra(Config.EXTRA_SMS_CODE, code)
            .putExtra(Config.EXTRA_SMS_CODE_COPY_ONLY, true)
        val copyPendingIntent = PendingIntent.getBroadcast(
            context,
            code.hashCode() xor 0x5f,
            copyIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(copyPendingIntent)
            .setAutoCancel(true)
            // 0 表示一直留着，直到用户点掉或被下一条替换
            .apply {
                if (notifyMinutes > 0) setTimeoutAfter(notifyMinutes * 60_000L)
            }
            // 没填进去才需要用户点一下，这时横幅和动作都有意义
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .addAction(
                android.R.drawable.ic_menu_edit,
                context.getString(R.string.sms_code_action_fill),
                fillPendingIntent,
            )
        runCatching {
            val notification = builder.build()
            if (!island) {
                post(context, notification, false)
                return@runCatching
            }
            val seq = showSeq.incrementAndGet()
            val sourceLabel = source.ifBlank { context.getString(R.string.sms_code_island_source) }
            val applyIslandAndPost = {
                SmsCodeIslandNotification.apply(
                    context = context,
                    notification = notification,
                    code = code,
                    source = sourceLabel,
                    hint = context.getString(R.string.sms_code_island_hint),
                    copyActionTitle = context.getString(R.string.sms_code_action_copy),
                    ticker = context.getString(R.string.sms_code_island_ticker),
                    copyPendingIntent = copyPendingIntent,
                )
                post(context, notification, true)
            }
            // 超级岛只有一格：跳转岛还在等人点就先排队，别把两个按钮挤掉
            val waiting = FocusIslandSlot.jumpRemainingMillis()
            if (waiting <= 0L) {
                applyIslandAndPost()
                return@runCatching
            }
            HyperLog.d(TAG, "island slot busy with jump, defer ${waiting}ms")
            deferThread.postDelayed({
                // 排队期间又来了新的一条：旧的这条已经不新鲜了，交给新的去弹
                if (seq != showSeq.get()) return@postDelayed
                runCatching {
                    if (FocusIslandSlot.jumpRemainingMillis() > 0L) {
                        // 等不到空位就退化成普通通知：内容不能丢，只是不抢焦点
                        HyperLog.d(TAG, "island slot still busy, post as normal notification")
                        post(context, notification, false)
                    } else {
                        applyIslandAndPost()
                    }
                }
            }, islandDeferDelay(waiting, ISLAND_DEFER_GUARD_MILLIS, MAX_ISLAND_DEFER_MILLIS))
        }.onFailure { HyperLog.d(TAG, "post sms code notification failed", it) }
    }

    /**
     * 发通知，并在需要时处理小米的焦点通知限制。
     *
     * 用户没开「绕过超级岛限制」就直接发。开了的话：第一次先正常发，看系统有没有把
     * `miui.focus.param` 剥掉；被剥掉才断网重发，并把结论缓存下来给后面几条用——
     * 而不是每条验证码都拉起 app_process、断一次网。
     */
    private fun post(context: Context, notification: android.app.Notification, island: Boolean) {
        val manager = NotificationManagerCompat.from(context)
        val postNow = { manager.notify(NOTIFICATION_ID, notification) }
        if (!island) {
            postNow()
            return
        }
        val bypassEnabled = SettingsRepository(context).readMiuiIslandBypassRestriction()
        if (!bypassEnabled) {
            postNow()
            return
        }
        when (islandNeedsBypass) {
            false -> postNow()
            true -> MiuiXmsfNetworkBlocker.notifyWithTemporaryBlock(context, postNow)
            null -> {
                postNow()
                // 读回通知得等系统处理完，这 350ms 绝不能挂在调用线程上（广播接收是主线程）
                probeExecutor.execute {
                    Thread.sleep(350)
                    val kept = runCatching {
                        manager.activeNotifications
                            .firstOrNull { it.id == NOTIFICATION_ID }
                            ?.notification
                            ?.extras
                            ?.getString(FOCUS_PARAM)
                    }.getOrNull()
                    val blocked = kept.isNullOrEmpty()
                    islandNeedsBypass = blocked
                    HyperLog.d(TAG, "miui island probe blocked=$blocked")
                    if (blocked) {
                        // 参数被剥掉了，这条得断网重发一次，岛才出得来
                        MiuiXmsfNetworkBlocker.notifyWithTemporaryBlock(context, postNow)
                    }
                }
            }
        }
    }

    fun cancel(context: Context) {
        postedCode = ""
        runCatching { NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID) }
    }

    /**
     * 填入成功后撤通知：只撤「挂着的正是这条码」的那条。
     *
     * 通知只有一个 id、短信和邮件共用，无脑撤会把另一条还没用的码一起撤掉——
     * 用户看着通知消失，手里那条码也没了。
     *
     * @return 真的撤了才返回 true；撤的是别家的码就什么都不做。
     */
    fun cancelAfterFill(context: Context, code: String): Boolean {
        if (!shouldCancelPostedNotification(postedCode, code)) {
            if (postedCode.isNotEmpty()) {
                HyperLog.d(TAG, "keep notification of another code, filled len=${code.length}")
            }
            return false
        }
        cancel(context)
        return true
    }
}

/**
 * 排队要等多久：跳转岛剩余时间加一点余量，但不该超过上限。
 *
 * 余量是必须的（闹钟可能早醒一点点），所以上限必须比「最长占用 + 余量」大；
 * 抽出来单测钉住这个关系，免得以后调上限又把它吃掉。
 */
internal fun islandDeferDelay(waitingMillis: Long, guardMillis: Long, maxMillis: Long): Long =
    (waitingMillis.coerceAtLeast(0L) + guardMillis.coerceAtLeast(0L)).coerceAtMost(maxMillis)

/**
 * 填入成功之后该不该撤那条通知。
 *
 * 通知共用一个 id，短信和邮件都会往上挂：这条码填进去了，不等于通知上挂的就是这条码。
 * 只认「挂着的码就是刚填进去的码」，别的码继续留着——用户还没用上。
 */
internal fun shouldCancelPostedNotification(postedCode: String, filledCode: String): Boolean =
    postedCode.isNotEmpty() && postedCode == filledCode
