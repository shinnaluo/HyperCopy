package io.github.hypercopy.mail

import android.app.Notification
import android.content.BroadcastReceiver
import android.graphics.Bitmap
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.mail.MailHintStore
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.notice.NoticeRecorder
import io.github.hypercopy.sms.SmsCodeDispatcher
import io.github.hypercopy.sms.SmsCodeEcho
import io.github.hypercopy.sms.SmsNotificationGuard
import io.github.hypercopy.sms.SmsNotificationSuppressor
import io.github.hypercopy.sms.SmsNotificationText

/**
 * 从邮箱 App 的通知里捡验证码。
 *
 * 只认通知正文里的文字，不碰收件箱、不存任何邮箱账号。拿到正文后直接交给短信那条
 * [SmsCodeDispatcher]，提取、去重、写剪贴板、超级岛、自动填入全部复用同一套逻辑，
 * 于是「短信验证码」和「邮箱验证码」在用户眼里就是同一个功能，只是来源不同。
 *
 * 电量上只多一个空转的监听回调：系统有通知才回调，没通知就完全不耗电，这也是选通知
 * 监听而不是 IMAP 轮询的原因。
 *
 * 它还兼任 IMAP 兜底通道的两个开关点：连上时排一次闹钟（重启后闹钟会丢，这是唯一
 * 可靠的重排时机），息屏亮起时补查一次。
 */
class MailCodeNotificationListener : NotificationListenerService() {
    private var screenReceiver: BroadcastReceiver? = null

    /**
     * 邮箱标题判据的词表。
     *
     * 懒加载：监听服务是常驻进程里第一个起来的组件，别在 onCreate 就读盘；
     * 真到有邮件通知进来时才读一次，之后走 store 自己的内存缓存。
     */
    private val hintStore by lazy { MailHintStore(this) }

    /** 通知图片的 OCR 专用线程：识别要几百毫秒以上，不能占着通知回调的主线程。 */
    private val ocrExecutor = java.util.concurrent.Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "HyperCopy-MailNotificationOcr").apply { isDaemon = true }
    }

    /** 每个邮箱 App 上次真正跑 OCR 的时间；用来把连着弹的几条压成一次识别。 */
    private val lastOcrAt = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /**
     * 领取一次 OCR 机会。
     *
     * 同一个邮箱 App 在 [OCR_COOLDOWN_MILLIS] 内只放一次：批量营销邮件往往几条接连弹出，
     * 每条都排进单线程池会让识别器一直忙，而这种情况本来就认不出码。
     */
    private fun claimOcrSlot(label: String): Boolean {
        val now = System.currentTimeMillis()
        var claimed = false
        lastOcrAt.compute(label) { _, previous ->
            val last = previous ?: 0L
            if (previous == null || now - last >= OCR_COOLDOWN_MILLIS) {
                claimed = true
                now
            } else {
                last
            }
        }
        return claimed
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        // 拦截短信应用通知要主动扫当前挂着的通知，那条路得能拿到这个服务实例
        SmsNotificationSuppressor.attach(this)
        // 开机后系统会把这个服务绑起来，闹钟跟着重排；用户关掉通知使用权就只剩 App 自己启动时再排
        MailCodePoller.schedule(this)
        registerScreenReceiver()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        SmsNotificationSuppressor.detach(this)
        unregisterScreenReceiver()
    }

    override fun onDestroy() {
        SmsNotificationSuppressor.detach(this)
        unregisterScreenReceiver()
        runCatching { ocrExecutor.shutdownNow() }
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val posted = sbn ?: return
        // 短信应用自己弹的那条，和我们刚提取出来的码重复：撤掉它，用户就只看到一条带「填入」的通知。
        // 这段放在最前面——后面的邮箱白名单判断会直接 return，短信通知根本走不到那一步。
        // 整个回调只建一个设置仓库，两条判断共用
        val settings = SettingsRepository(this)
        if (suppressSmsAppNotification(posted, settings)) return
        // 这个回调是全机每一条通知都会走进来的：先看总开关，关着时只读一个键就返回。
        // 以前是先把包名丢给白名单判一遍（为此要建设置仓库、读追加包名、切字符串），
        // 开关关着也照做一次，纯属白花。
        // 记录通知是独立开关，和邮箱验证码互不影响：邮箱关着也照样记
        NoticeRecorder.handle(this, posted)
        if (!settings.readMailCodeEnabled()) return
        val label = MailPackages.labelFor(this, posted.packageName, settings.readMailExtraPackages()) ?: return
        val notification = posted.notification ?: return
        // 同一封邮件的「摘要」那条没有正文，处理了只会多记一条空的
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras = notification.extras ?: return
        val body = notificationText(notification).orEmpty()
        // 通知标题在邮件 App 里通常就是发件人，用来在活动记录里指认「是哪一封」
        val senderHint = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        // 通知里没有数字，三种可能：不是验证码邮件、码在正文图片里（Apple、部分银行）、
        // 通知只写了「请查看邮件」。后两种才值得动 OCR 和一次收信；促销、账单、发货通知
        // 同样「没有数字」，但一天十几封，全拉去跑 ML Kit 纯属白耗电，先用意图词过一道。
        // 主题行（邮件 App 把「主题 + 首行摘要」放在 TEXT / BIG_TEXT 里，TITLE 位是发件人）。
        // 判定按这两个字段分开做：主题回答「这封在说什么」，发件人只用来认「是不是发码的号」。
        val subjectHint = notificationSubject(notification).orEmpty()
        if (body.isEmpty() || body.none { it.isDigit() }) {
            // 正文没有数字只说明「码不在通知里」，不代表这封不是发码邮件：QQ 邮箱的通知常常
            // 只写发件人和主题，所以先按主题判一档，再决定要不要立刻收一次信。
            // 词表从 store 现取：云端包换过之后，这里下一条通知就用新词，不用重启监听
            when (MailIntent.hintOf(subjectHint.ifBlank { body }, senderHint, hintStore.current())) {
                MailIntent.MailHint.Strong -> {
                    // 主题明写着验证码：先试通知里的图（有些邮箱把码画在图里），认不到就立刻收信
                    if (tryImageThenPoll(posted, label, senderHint)) return
                    HyperLog.d(TAG, "mail notification from $label has strong code subject, urgent poll")
                    MailCodePoller.requestPoll(this, urgent = true)
                }

                MailIntent.MailHint.Weak -> {
                    // 只写到「登录 / 安全提醒」这类间接说法：值得看一眼，但不值得花 OCR。
                    // 这种标题在营销邮件里也会出现（“登录领券”“账户安全月”），所以再卡一道
                    // 每小时配额，免得一天几十封广告把 IMAP 拨穿。
                    if (!claimWeakPoll()) {
                        HyperLog.d(TAG, "mail notification from $label weak subject, quota used up, wait for timer")
                        return
                    }
                    HyperLog.d(TAG, "mail notification from $label weak subject, urgent poll within quota")
                    MailCodePoller.requestPoll(this, urgent = true)
                }

                MailIntent.MailHint.None -> {
                    HyperLog.d(TAG, "mail notification from $label not code-like, skip urgent poll")
                }
            }
            return
        }

        HyperLog.d(TAG, "mail notification from $label, len=${body.length}")
        SmsCodeDispatcher.dispatchMail(this, body, label)
    }

    /**
     * 撤掉短信应用自己弹的通知。
     *
     * 只在设置里开了「拦掉短信应用的通知」、包名确实是默认短信应用、而且正文里带着刚认出的那个码时
     * 才动手。三个条件缺一不可：短信应用还会弹「话费提醒」「流量预警」这类通知，正文里没有那个码，
     * 那些一条都不该碰。
     *
     * @return true 表示这条通知已经被处理掉，调用方不要再往下走
     */
    private fun suppressSmsAppNotification(
        posted: StatusBarNotification,
        settings: SettingsRepository,
    ): Boolean {
        // 全机每条通知都会走进来一次，先读开关；关着就到此为止
        val enabled = settings.readSmsSuppressNotification()
        if (!enabled) return false
        val defaultSms = runCatching { android.provider.Telephony.Sms.getDefaultSmsPackage(this) }.getOrNull()
        val notification = posted.notification ?: return false
        // 会话式通知（MessagingStyle）正文在 EXTRA_MESSAGES 里，EXTRA_TEXT 是空的——
        // 只读 EXTRA_TEXT 的话，这类短信应用的通知永远判成「没文字」而放过
        val text = SmsNotificationText.of(notification) ?: return false
        val suppress = SmsNotificationGuard.shouldSuppress(
            enabled = enabled,
            defaultSmsPackage = defaultSms,
            packageName = posted.packageName,
            matchesMessage = SmsCodeEcho.matches(text),
        )
        if (!suppress) return false
        val cancelled = runCatching { cancelNotification(posted.key) }.isSuccess
        HyperLog.d(TAG, "sms app notification cancelled=$cancelled")
        // 撤掉了就不用再往下走：这条不是验证码邮件，也不该催 IMAP 轮询
        return cancelled
    }

    /**
     * 弱信号（主题只写「登录 / 安全提醒」）触发收信的小时配额。
     *
     * 强信号不限次数：主题里明写验证码的邮件一天没几封。弱信号不一样——「账户」「security」
     * 这类词在营销标题里到处都是，不限次数等于把 v1.368 省下的那点又还回去。配额按小时重置，
     * 记在服务实例上：服务被系统回收后计数归零，这没关系，它本来就只是防连续轰炸。
     */
    private var weakPollWindowStart = 0L
    private var weakPollCount = 0

    private fun claimWeakPoll(): Boolean {
        val now = System.currentTimeMillis()
        if (now - weakPollWindowStart >= WEAK_POLL_WINDOW_MILLIS) {
            weakPollWindowStart = now
            weakPollCount = 0
        }
        if (weakPollCount >= WEAK_POLL_LIMIT) return false
        weakPollCount++
        return true
    }

    /** 主题行：邮件 App 把「主题 + 首行摘要」放在这几个位里，TITLE 位是发件人。 */
    private fun notificationSubject(notification: Notification): String? {
        val extras = notification.extras ?: return null
        return buildList {
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.let { add(it.toString()) }
            extras.getCharSequence(Notification.EXTRA_TEXT)?.let { add(it.toString()) }
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { add(it.toString()) }
        }.joinToString(" ").trim().takeIf { it.isNotEmpty() }
    }

    /** 通知里能读到的文字。正文提取和短信通知抑制共用这一处，避免两套口径。 */
    private fun notificationText(notification: Notification): String? {
        val extras = notification.extras ?: return null
        return buildList {
            extras.getCharSequence(Notification.EXTRA_TITLE)?.let { add(it.toString()) }
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.let { add(it.toString()) }
            extras.getCharSequence(Notification.EXTRA_TEXT)?.let { add(it.toString()) }
            extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)?.forEach { add(it.toString()) }
        }.joinToString(" ").trim().takeIf { it.isNotEmpty() }
    }

    /**
     * 通知只带图（或只写「请查看邮件」）时，先试着认通知里那张大图。
     *
     * OCR 要几百毫秒到几秒，绝不能挂在通知回调的主线程上，所以丢给单线程池；
     * 认到纯数字码就直接派发（不再等 IMAP），认不到再催轮询。
     *
     * @return true 表示已经接手处理（调用方不要再催轮询）
     */
    private fun tryImageThenPoll(sbn: StatusBarNotification, label: String, senderHint: String): Boolean {
        val settings = SettingsRepository(this)
        if (!settings.readMailOcrEnabled()) return false
        // 同一个邮箱 App 一分钟内只识别一次：批量营销邮件会连着弹好几条，
        // 每条都排进单线程池等于让 ML Kit 一直忙着，既不省电也没意义
        if (!claimOcrSlot(label)) return false
        // 和派发侧同一口径：用户自定义的关键词、正则在这里也得算数，否则他的词能认出码、
        // 这里按内置词表却认不出，图上明明有码却被记成「没认出来」
        val rules = MailCodeRules.of(settings)
        val bitmap = readPicture(sbn.notification) ?: return false
        ocrExecutor.execute {
            val text = runCatching { MailImageOcr.recognize(bitmap) }.getOrNull()
            // 只认纯数字：图上的字母最容易认错，认错一个就是一条错码
            val code = text?.let { rules.extract(it, digitsOnly = true) }
            if (code != null) {
                HyperLog.d(TAG, "notification image produced code len=${code.length}")
                runCatching { SmsCodeDispatcher.dispatchMail(this, "验证码 $code", label) }
            } else {
                // 通知里确实有图却没认出码：记一条再催轮询，别让用户以为邮件根本没到
                runCatching { SmsCodeDispatcher.recordImageMiss(this, label, senderHint) }
                runCatching { MailCodePoller.requestPoll(this, urgent = true) }
            }
        }
        return true
    }

    /** 通知里的大图：优先 `EXTRA_PICTURE`，回落到 BigPictureStyle 用的那张。 */
    private fun readPicture(notification: Notification?): Bitmap? {
        val extras = notification?.extras ?: return null
        val keys = listOf(Notification.EXTRA_PICTURE, "android.bigPicture")
        keys.forEach { key ->
            val bitmap = runCatching {
                extras.getParcelable(key, Bitmap::class.java)
            }.getOrNull()
            if (bitmap != null && bitmap.width > 0 && bitmap.height > 0) return bitmap
        }
        return null
    }

    /**
     * 亮屏补查。
     *
     * `ACTION_SCREEN_ON` 不能写在 manifest 里（系统不向静态注册者广播），只能趁服务活着时
     * 动态注册。服务被系统绑着的时候基本等于「进程在」，所以这条路在正常场景下一直有效。
     */
    private fun registerScreenReceiver() {
        if (screenReceiver != null) return
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent?) {
                MailCodePoller.requestPoll(context)
            }
        }
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        runCatching {
            // minSdk 33：注册广播必须带导出标志，这里固定不导出
            registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            screenReceiver = receiver
        }.onFailure { HyperLog.d(TAG, "register screen receiver failed", it) }
    }

    private fun unregisterScreenReceiver() {
        val receiver = screenReceiver ?: return
        runCatching { unregisterReceiver(receiver) }
        screenReceiver = null
    }

    private companion object {
        const val TAG = HyperLog.TAG

        /** 同一邮箱 App 的图片识别冷却：一分钟内只认一张，够覆盖「一条验证码 + 一条广告」。 */
        const val OCR_COOLDOWN_MILLIS = 60_000L

        /** 弱信号每小时最多催几次收信。强信号不限：主题明写验证码的邮件一天也没几封。 */
        const val WEAK_POLL_LIMIT = 6

        /** 弱信号配额的重置窗口。 */
        const val WEAK_POLL_WINDOW_MILLIS = 60 * 60 * 1000L
    }
}