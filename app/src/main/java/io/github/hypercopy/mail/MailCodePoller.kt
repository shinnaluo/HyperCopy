package io.github.hypercopy.mail

import io.github.hypercopy.HyperLog.TAG
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.SmsCodeRuleRepository
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.notify.AppNotificationChannels
import io.github.hypercopy.sms.SmsCodeDispatcher
import io.github.hypercopy.ui.framework.MainActivity
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 邮箱验证码的兜底通道：定时去 IMAP 收件箱翻最近几封邮件。
 *
 * 主通道是通知监听（[MailCodeNotificationListener]）——邮件 App 弹通知时顺手就能拿到验证码，
 * 不耗电也不碰账号。这条路只在「邮件 App 没开通知」或「通知里没带验证码」时才用得上，
 * 所以频率压到最低：白天 15 分钟起、夜里按小时，连续几轮没收到邮件就翻倍退避到 1 小时；
 * 用户亮屏回前台或回到 App 时按当前退避档位补查一次，息屏期间完全不跑。
 *
 * 调度的两个细节：
 * - 用 `setAndAllowWhileIdle` 的单次闹钟，每轮结束再排下一轮。`setInexactRepeating` 在 Doze
 *   里会被无限期推迟，兜底通道反而最先失效。
 * - 重启后闹钟会丢。系统在开机时会把通知监听服务绑起来，所以只要用户给过通知使用权，
 *   [MailCodeNotificationListener] 起来时会顺手重排一次（见那里）。
 */
object MailCodePoller {
    private const val REQUEST_CODE = 4211

    private const val NOTIFICATION_ID = 1202

    /** 同一时刻只跑一轮：闹钟和亮屏补查同时进来时，第二次直接放弃。 */
    private val running = AtomicBoolean(false)

    /** 有没有一轮正在跑。界面点「立即检查」时用来判断该等一会儿还是该提示。 */
    val isBusy: Boolean get() = running.get()

    /**
     * 强信号之后还要盯多久。
     *
     * 邮箱 App 的通知通常在它自己取到信时就弹了，而邮件落到 IMAP 上可能还晚一两秒；
     * 只查一次就收手，很容易第一次空手、然后干等一小时闹钟——用户看到的还是「没反应」。
     * 这里在之后的半分钟里补几次，抓到邮件（空查连击清零）就立刻停。
     */
    internal val BURST_DELAYS_MILLIS = longArrayOf(4_000L, 6_000L, 10_000L, 15_000L, 20_000L)

    /**
     * 一轮检查的去向。
     *
     * 以前 [pollNow] 返回 Unit，三种「压根没跑」的情形在界面上和「跑完了」长得一模一样：
     * 用户点一下「立即检查」，转圈闪一下就没了，状态、上次检查时间全不动，看着像按钮坏了。
     */
    enum class MailPollResult {
        /** 真跑了一轮，成功失败都算；结果落在状态里，界面重新读一次就能看到。 */
        Ran,

        /** 已经有一轮在跑，这一次没跑。 */
        SkippedBusy,

        /** 总开关关着。 */
        SkippedOff,

        /** 地址或授权码没填齐，排不上。 */
        SkippedNoAccount,
    }

    /**
     * 唯一的轮询线程。
     *
     * 原来是「每次请求都 new 一个单线程池再 shutdown」，亮屏补查频繁时线程建了又拆；
     * 收信是串行的事，一个常驻守护线程就够，跑完就闲着不占 CPU。
     */
    @Volatile
    private var executor: java.util.concurrent.ExecutorService? = null

    private fun pollExecutor(): java.util.concurrent.ExecutorService {
        executor?.let { return it }
        return synchronized(this) {
            executor ?: java.util.concurrent.Executors
                .newSingleThreadExecutor { runnable ->
                    Thread(runnable, "HyperCopy-MailPoll").apply { isDaemon = true }
                }
                .also { executor = it }
        }
    }

    /**
     * 排下一次检查。
     *
     * 开关关着或账号没配齐就撤掉闹钟，别留一个什么都不做的定时器在系统里。
     * 间隔不再写死：夜间按小时，白天 15 分钟起，连着几轮没邮件再翻倍退避（[MailPollPolicy]）。
     */
    fun schedule(context: Context) {
        val app = context.applicationContext
        val settings = SettingsRepository(app)
        if (!settings.readMailCodeEnabled() || !settings.hasMailImapAccount()) {
            cancel(app)
            return
        }
        val alarmManager = app.getSystemService(AlarmManager::class.java) ?: return
        val interval = MailPollPolicy.timerIntervalMillis(
            emptyStreak = settings.readMailEmptyStreak(),
        )
        val at = System.currentTimeMillis() + interval
        runCatching { alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pendingIntent(app)) }
            .onFailure { HyperLog.d(TAG, "schedule mail poll failed", it) }
    }

    fun cancel(context: Context) {
        val app = context.applicationContext
        runCatching { app.getSystemService(AlarmManager::class.java)?.cancel(pendingIntent(app)) }
    }

    /**
     * 刚填完授权码 / 刚打开开关：把退避清零并立刻排一轮。
     *
     * 退避是「你最近没收到验证码」的推断，配置刚变过时这个推断已经不成立了。
     */
    fun resetBackoff(context: Context) {
        SettingsRepository(context.applicationContext).persistMailEmptyStreak(0)
        schedule(context)
    }

    /**
     * 顺势补查一次（亮屏、回到前台、通知里看着像验证码）。
     *
     * 这是「顺手查一下」，不是用户点的那一下：先看两件事——息屏时不查；距上次检查还没到
     * 本轮冷却就不查。冷却时间随「连续空查轮数」增长（2 分钟 → 15 分钟），见 [MailPollPolicy]。
     *
     * 息屏时不查，但 [urgent] 的那一下不会白丢：记一笔待查，等下一次亮屏的首个请求按强查补上。
     * 否则「锁屏时到了封验证码邮件」这条最常走的路，要等 2–15 分钟冷却才动，码早过期了。
     * 待查的兑现点在 [pollNow]：只要能真跑一轮就算兑过，不限于走这一条路进来的。
     *
     * 界面上点「立即检查」不走这里，直接调 [pollNow]：那条路要能拿到去向（
     * [MailPollResult]），也要能绕开这两道闸。
     */
    fun requestPoll(context: Context, urgent: Boolean = false) {
        val app = context.applicationContext
        val settings = SettingsRepository(app)
        if (!settings.readMailCodeEnabled() || !settings.hasMailImapAccount()) return
        // 息屏时不跑：轮询要连 TLS，锁屏里跑纯属耗电。但「息屏时刚弹了新邮件通知」不能就此丢掉——
        // 用户下一秒就要解锁拿码，等到亮屏却只按 2–15 分钟冷却补查一次，码早过期了。
        // 所以息屏时只记一笔，等下一次亮屏的第一下当强查补上（见 registerScreenReceiver）。
        if (!isInteractive(app)) {
            if (urgent && !settings.readMailUrgentPending()) {
                settings.persistMailUrgentPending(true)
                HyperLog.d(TAG, "mail poll deferred, screen off; will check on next screen on")
            }
            return
        }
        // 亮屏这一路本来是「顺手查一下」，但息屏期间攒下的那笔待查属于补漏，必须按强查走。
        val pending = settings.readMailUrgentPending()
        val strong = urgent || pending
        // 「刚弹了一条新邮件通知」不走亮屏的 2–15 分钟冷却：邮件已经躺在服务器上了，
        // 让用户盯着一个正常的码干等一小时闹钟，是这个功能最难受的失败方式。
        // urgent 只留 30 秒防抖，挡的是同一条通知连弹几次。
        val cooldown = if (strong) {
            MailPollPolicy.URGENT_DEBOUNCE_MILLIS
        } else {
            MailPollPolicy.opportunisticCooldownMillis(settings.readMailEmptyStreak())
        }
        // 时间往回改过的话差值是负数，不能当成「刚查过」——否则时钟错了多久就多久不补查
        val sinceLast = System.currentTimeMillis() - settings.readMailLastPollAt()
        if (sinceLast in 0 until cooldown) {
            // 以前这里静默返回：日志里一行都不留，事后完全分不清「没收到通知」
            // 和「收到了但被冷却挡回去」——这一轮就是这么瞎掉的
            HyperLog.d(TAG, "mail poll skipped, ${(cooldown - sinceLast) / 1000}s of cooldown left")
            return
        }
        pollExecutor().execute {
            runCatching { pollNow(app) }.onFailure { HyperLog.d(TAG, "mail poll failed", it) }
            // 强信号这一趟不能「查一下就走」：邮件可能还差一秒才落进 IMAP
            if (strong) runCatching { burst(app) }.onFailure { HyperLog.d(TAG, "mail burst failed", it) }
        }
    }

    /**
     * 强信号之后的连查：抓不到邮件就按 [BURST_DELAYS_MILLIS] 再试几轮，抓到就停。
     *
     * 判停用空查连击：真抓到邮件时 [pollNow] 会把它清零，所以这里不用另外记账。
     * 息屏、关开关、账号被清掉都会立刻收手，不会留一个后台线程自己跑。
     */
    private fun burst(app: Context) {
        val settings = SettingsRepository(app)
        BURST_DELAYS_MILLIS.forEach { delay ->
            if (!shouldKeepBursting(app, settings)) return
            Thread.sleep(delay)
            if (!shouldKeepBursting(app, settings)) return
            runCatching { pollNow(app) }.onFailure { HyperLog.d(TAG, "mail poll failed", it) }
        }
    }

    private fun shouldKeepBursting(app: Context, settings: SettingsRepository): Boolean =
        settings.readMailCodeEnabled() &&
            settings.hasMailImapAccount() &&
            // 上一轮抓到了邮件：连击已清零，没必要再盯
            settings.readMailEmptyStreak() > 0 &&
            isInteractive(app)

    /**
     * 真跑一轮；阻塞，调用方负责放到后台线程。
     *
     * 返回这一轮到底跑了没有：没跑的原因要能传到界面上，见 [MailPollResult]。
     */
    fun pollNow(context: Context): MailPollResult {
        val app = context.applicationContext
        if (!running.compareAndSet(false, true)) return MailPollResult.SkippedBusy
        // 这一轮把下一轮闹钟排上了没有。开跑前排过一次之后，finally 里就不必再排一遍：
        // 每次 setAndAllowWhileIdle 都是一次闹钟 IPC，排两遍只是把刚设好的时间往后推几秒
        var armed = false
        try {
            val settings = SettingsRepository(app)
            if (!settings.readMailCodeEnabled()) return MailPollResult.SkippedOff
            if (!settings.hasMailImapAccount()) {
                // 未配置不是一个结论，时间戳要一起清掉：留着当下时间，页面上会多出一行
                // 「未配置 · 刚刚」，看着像刚查过一轮；而清空地址/授权码那条路写的是 0L，
                // 同一种情况两处写法不一样，界面上就长两个样
                settings.persistMailStatus(Config.MAIL_STATUS_NONE, 0L)
                return MailPollResult.SkippedNoAccount
            }
            // 这一轮真开跑了，息屏时攒下的那笔待查就算兑现——不管它是被亮屏强查、闹钟
            // 还是界面上的「立即检查」叫起来的。清在这里而不是 requestPoll 里，是因为
            // 那两条路兑过之后标记还挂着，下一次亮屏会白打一轮 55 秒连查。
            if (settings.readMailUrgentPending()) settings.persistMailUrgentPending(false)
            val previous = settings.readMailStatus()
            val streakBefore = settings.readMailEmptyStreak()
            // 这一轮是在什么间隔上跑的要记下来：邮件可能是上一轮之后才到的，
            // 用固定的 30 分钟窗口判就会把它当过期（见 MailRecency.windowMinutes）
            val intervalMinutes = MailPollPolicy.intervalMinutes(streakBefore)
            settings.persistMailLastPollAt(System.currentTimeMillis())
            // 先把下一轮排上再连网：系统随时可能在收信途中把进程收掉，只靠 finally 里排的话，
            // 被收掉的那一次之后整条兜底通道就没有下一次闹钟了，而且用户看不到任何异常。
            schedule(app)
            armed = true
            val outcome = ImapClient.fetchRecent(
                address = settings.readMailQqAddress(),
                authCode = settings.readMailQqAuthCode(),
                sinceUid = settings.readMailLastUid(),
                uidValidity = settings.readMailUidValidity(),
                // OCR 关着就别解图片：base64 解码 + 内存里撂着几张图，白花
                collectImages = settings.readMailOcrEnabled(),
            )
            when (outcome) {
                ImapClient.Outcome.AuthFailed -> {
                    HyperLog.d(TAG, "mail auth failed")
                    settings.persistMailStatus(Config.MAIL_STATUS_AUTH)
                    // 只在状态从别的值翻成失败时提醒一次：QQ 改密码会让授权码全失效，
                    // 不提示的话用户只会觉得「这功能不工作了」
                    if (previous != Config.MAIL_STATUS_AUTH) notifyAuthFailed(app)
                }

                ImapClient.Outcome.NetworkFailed -> {
                    HyperLog.d(TAG, "mail network failed")
                    settings.persistMailStatus(Config.MAIL_STATUS_NETWORK)
                }

                is ImapClient.Outcome.Messages -> handleMessages(app, settings, outcome, intervalMinutes)
            }
            // 空查连击只在这里更新：取到新邮件就清零，否则累加，下一轮的间隔由它决定
            val hadMessages = outcome is ImapClient.Outcome.Messages && outcome.list.isNotEmpty()
            settings.persistMailEmptyStreak(MailPollPolicy.nextStreak(streakBefore, hadMessages))
            return MailPollResult.Ran
        } finally {
            running.set(false)
            // 只有「还没排过就返回」的两种情形要在这里补一次（开关关着 / 账号没配齐时会走
            // schedule → cancel 把旧闹钟撤掉）；已经排过的那条路别再排第二遍
            if (!armed) schedule(app)
        }
    }

    /**
     * 收信箱那一批的处理：派发、留痕、游标与 UIDVALIDITY 写回。
     *
     * 从 [pollNow] 里拆出来的：这段本来嵌在 `when` 的两层缩进里，加上内层还有分支，
     * 最深处一百来列。逻辑没动，只是让读的人不用一边数缩进一边找游标在哪写回。
     */
    private fun handleMessages(
        app: Context,
        settings: SettingsRepository,
        outcome: ImapClient.Outcome.Messages,
        intervalMinutes: Long,
    ) {
        val list = outcome.list
        // UIDVALIDITY 变了说明服务器把 UID 从头重新数过，本地游标已经没有意义：
        // 按「新邮箱的第一批」处理，别拿它去比大小
        val previousUid = if (outcome.cursorReset) 0L else settings.readMailLastUid()
        var maxUid = previousUid
        val ocrEnabled = settings.readMailOcrEnabled()
        // 判断「正文里有没有码」要和派发侧同一口径，别再拿内置词表另算一遍。
        // 派发侧是先走验证码规则库、再退回关键词 + 正则，这里把同一份规则也带上：
        // 只带关键词时，规则库认得出、关键词认不出的邮件会被判成「没码」白跑一遍 OCR
        val rules = MailCodeRules.of(
            settings,
            runCatching { SmsCodeRuleRepository(app).rules() }.getOrDefault(emptyList()),
        )
        // 第一次跑只记账不派发：收件箱里躺着的旧验证码一旦被写进剪贴板，
        // 用户会拿着过期码反复填错，而这批邮件本来就没有一条是「刚收到的」
        val warmStart = previousUid <= 0L
        var dispatched = 0
        var skippedStale = 0
        var staleOldest = 0L
        val window = MailRecency.windowMinutes(Config.MAIL_FRESH_MINUTES, intervalMinutes)
        if (!warmStart) {
            val now = System.currentTimeMillis()
            list.forEach { message ->
                if (message.uid > maxUid) maxUid = message.uid
                if (!MailRecency.isFresh(message.sentAt, now, window)) {
                    skippedStale++
                    // 记下最久的那封有多旧：用户要知道的是「我错过了多久」，不是精确到秒
                    if (message.sentAt > 0) {
                        val age = now - message.sentAt
                        if (age > staleOldest) staleOldest = age
                    }
                    return@forEach
                }
                SmsCodeDispatcher.dispatchMail(
                    app,
                    composeText(app, message, ocrEnabled, rules),
                    mailLabel(app),
                )
                dispatched++
            }
            // 过期没派发也要留痕：这一批大概率是「轮询被系统掐掉后又恢复」，
            // 不留记录的话用户只看到「什么都没发生」，实际是收到了但晚了
            SmsCodeDispatcher.recordStaleMail(app, mailLabel(app), skippedStale, staleOldest)
        } else {
            list.forEach { if (it.uid > maxUid) maxUid = it.uid }
            if (outcome.cursorReset && list.isNotEmpty()) {
                // 这一批没派发，但也不能当没发生：留一条记录，用户才知道
                // 「收件箱里有邮件、只是没被用上」
                val oldest = list.map { it.sentAt }.filter { it > 0L }.minOrNull() ?: 0L
                val age = if (oldest > 0L) System.currentTimeMillis() - oldest else 0L
                SmsCodeDispatcher.recordStaleMail(app, mailLabel(app), list.size, age)
            }
        }
        // 游标要往前走，哪怕这批邮件里没一条是验证码：否则同一批会被每 15 分钟翻一遍。
        // 重置游标那一轮必须无条件写回：新序列的 UID 一定比旧游标小，
        // 走「更大才写」的比较会把作废的大数一直留着，下一轮又静默
        if (outcome.cursorReset || maxUid > settings.readMailLastUid()) {
            settings.persistMailLastUid(maxUid)
        }
        // 游标写回之后再记 UIDVALIDITY：反过来的话，中途被杀就是
        // 「新 UIDVALIDITY + 旧大游标」，正好又回到静默状态
        if (outcome.uidValidity > 0L) settings.persistMailUidValidity(outcome.uidValidity)
        settings.persistMailStatus(Config.MAIL_STATUS_OK)
        HyperLog.d(
            TAG,
            "mail poll fetched ${list.size}, dispatched=$dispatched, stale=$skippedStale, " +
                "window=${window}m, warmStart=$warmStart, cursor=$maxUid",
        )
    }

    private fun isInteractive(context: Context): Boolean {
        val power = context.getSystemService(PowerManager::class.java) ?: return true
        return power.isInteractive
    }

    private fun pendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, MailCodePollReceiver::class.java).setAction(Config.ACTION_MAIL_POLL)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    /** 授权码失效的提醒：点开落到 App 里，用户自己去重新生成一个。 */
    private fun notifyAuthFailed(context: Context) {
        AppNotificationChannels.ensure(context, AppNotificationChannels.MAIL_CODE)
        val open = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, AppNotificationChannels.MAIL_CODE)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(context.getString(R.string.mail_code_auth_failed_title))
            .setContentText(context.getString(R.string.mail_code_auth_failed_text))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(context.getString(R.string.mail_code_auth_failed_text)),
            )
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
            .onFailure { HyperLog.d(TAG, "post mail auth notification failed", it) }
    }

    /** 活动记录里显示的来源名，和短信的「尾号xxxx」区分开；文案随语言走，代码里不再硬写。 */
    private fun mailLabel(context: Context): String = context.getString(R.string.mail_source_qq)

    /**
     * 拼出交给提取器的文本。
     *
     * 主题里也常写「验证码：123456」，所以主题和正文一起拼。正文一个码都取不出来、邮件里又有
     * 图片时，才动 OCR——先把图片里认出来的字接到后面，仍交给同一套提取规则。
     * 正文已经能取到码的邮件绝不做 OCR，省电也避免把错字塞进剪贴板。
     *
     * OCR 只采信**纯数字**码：图上最容易认错的就是字母（`O`/`0`、`l`/`1`、`S`/`5`、`B`/`8`），
     * 认错一个字母就是一条错码。所以认出数字后补一句「验证码 xxx」交给统一提取器，
     * 让最终写到剪贴板的一定是那位数字，而不是识别出来的整段乱码。
     */
    private fun composeText(
        context: Context,
        message: ImapClient.MailMessage,
        ocrEnabled: Boolean,
        rules: MailCodeRules,
    ): String {
        val base = "${message.subject}\n${message.body}"
        if (!ocrEnabled || message.images.isEmpty()) return base
        // 和派发侧同一个顺序（规则库优先，取不到再退回关键词 + 正则）：
        // 只按关键词判的话，专项规则认得出的邮件会被当成「没码」，白跑一遍 OCR
        if (rules.hasCode(base)) return base
        val recognized = MailImageOcr.recognizeAll(message.images) ?: return base
        val code = rules.extract(recognized, digitsOnly = true)
        if (code == null) {
            HyperLog.d(TAG, "mail ocr found no digit code")
            // 纯图片邮件认不出码时不要静默：活动记录里留一条，用户才知道「这封是图码，我错过了」
            SmsCodeDispatcher.recordImageMiss(context, mailLabel(context), message.from)
            return base
        }
        HyperLog.d(TAG, "mail ocr produced code len=${code.length}")
        // 这里的「验证码」不是给用户看的文案，而是喂给统一提取器的关键词：改成别的语言反而取不出码
        return "$base\n验证码 $code"
    }
}