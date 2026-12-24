package io.github.hypercopy.sms

import io.github.hypercopy.HyperLog.TAG
import android.content.Context
import android.os.SystemClock
import io.github.hypercopy.HyperLog
import io.github.hypercopy.MiuiDevice
import io.github.hypercopy.R
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.rules.SmsCodeRuleEngine
import io.github.hypercopy.data.rules.SmsCodeRuleRepository
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.mail.MailIntent
import io.github.hypercopy.notify.AppNotificationChannels
import io.github.hypercopy.notify.shouldFallbackToClipboard

/**
 * 一条验证码的完整处理链：提取 → 去重 → 写剪贴板 → 记一笔 → 弹通知 →（可选）填入。
 *
 * 短信和邮箱共用这一条链，区别只在来源名和两个总开关：[dispatch] 走短信开关，
 * [dispatchMail] 走邮箱开关。写剪贴板、自动填入、通知留存这些选项两边共用一套配置——
 * 用户调好的「填多快、留几分钟」没有理由按来源再配一遍。
 *
 * 写到剪贴板和自动填入是两条独立的开关，各自互不影响。填入一律逐字键入：
 * 一次性粘贴会拉起 HyperOS 的剪贴板浮层，那层浮层在真机上会把系统界面带崩，这条路已废弃。
 *
 * 提取不到就静默返回。但「命中了关键词却没认出码」会留一条活动记录——这是判断要不要
 * 上图片识别、要不要扩关键词的唯一依据，不然一直在猜。
 */
object SmsCodeDispatcher {

    fun dispatch(
        context: Context,
        body: String,
        sender: String,
        timestampMillis: Long = 0L,
        simSlot: Int = -1,
    ) = handle(context, body, sender, fromMail = false, timestampMillis = timestampMillis, simSlot = simSlot)

    /** 邮箱来源：走邮箱总开关，通知走独立渠道，活动记录里显示「QQ邮箱」这类来源名。 */
    fun dispatchMail(context: Context, body: String, sender: String) = handle(context, body, sender, fromMail = true)

    private fun handle(
        context: Context,
        body: String,
        sender: String,
        fromMail: Boolean,
        timestampMillis: Long = 0L,
        simSlot: Int = -1,
    ) {
        if (body.isBlank()) return
        val settings = SettingsRepository(context)
        if (fromMail) {
            if (!settings.readMailCodeEnabled()) return
            // 代码托管 / CI 的通知不是验证码邮件：主题里那个 commit 短哈希
            // （`Run failed: Build - ci/xxx (03716b4)`）形状刚好落在 6-8 位字母数字里，
            // 不在这里拦一道，它就会被当成码复制、还记进活动记录
            if (MailIntent.isWorkNotice(body)) {
                HyperLog.d(TAG, "mail skipped: build/CI notice, not a code mail")
                return
            }
        } else if (!settings.readSmsCodeEnabled()) {
            return
        }

        val keywords = SmsCodeExtractor.parseKeywords(settings.readSmsCodeKeywords())
        // 先走规则库：专项规则（银行/运营商/开发者平台）能按各自的口径认码，
        // 认不出再退回老的「关键词 + 形态」提取。规则库没有命中时行为与以前完全一样。
        val ruleMatch = runCatching {
            SmsCodeRuleEngine.match(body, SmsCodeRuleRepository(context).rules())
        }.getOrNull()
        val code = ruleMatch?.code ?: SmsCodeExtractor.extract(
            body,
            keywords,
            SmsCodeExtractor.parsePattern(settings.readSmsCodePattern()),
        )
        if (code == null) {
            // 两个条件一起卡：正文里得真有数字（「验证码已过期，快来领券」这种不算），
            // 同一发送方 10 分钟只记一条，避免把活动记录刷满
            val looksLikeCode = body.any { it.isDigit() }
            if (looksLikeCode &&
                SmsCodeExtractor.hasKeyword(body, keywords) &&
                // 判重只看「两件事隔了多久」，跟墙上时钟没有关系；用单调时钟，
                // 用户手动改时间不会把刚到的验证码判成重复
                SmsCodeDeduplicator.acceptMiss(sender, SystemClock.elapsedRealtime())
            ) {
                // 短信只留发送方尾号：关键词和正文字数属于排查细节，日志里有，不该塞进用户看的历史；
                // 邮箱的来源本身就是「QQ邮箱」这种名字，直接用它
                EventLogRepository.record(
                    context,
                    EventKind.SmsCode,
                    context.getString(R.string.sms_record_unrecognized, sourceName(context, sender, fromMail)),
                )
            }
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (!SmsCodeDeduplicator.accept(body, sender, code, now, fromMail)) {
            HyperLog.d(TAG, "duplicated code, skip")
            return
        }

        // 记下这个码，通知监听那边据此撤掉短信应用自己弹的那条（设置里开了才生效）
        SmsCodeEcho.remember(code)
        // 短信应用的通知几乎总是比我们提取得更早：等 onNotificationPosted 回调已经来不及了，
        // 这里主动扫一遍当前挂着的通知，把带着这个码的那条撤掉
        if (!fromMail) runCatching { SmsNotificationSuppressor.sweep(context, code) }
        val company = SmsCodeExtractor.parseCompany(body)
        val writeClipboard = settings.readSmsCodeClipboard()
        val autoFill = settings.readSmsCodeAutoFill()

        var copied = if (writeClipboard) PrivilegedClipboard.write(context, code) else false
        HyperLog.d(TAG, "code extracted len=${code.length}, copied=$copied")
        // 活动记录就是验证码的唯一历史：只留「来源」和码本身，时间由事件带着；
        // 复制/填入的过程细节没必要写给用户看
        EventLogRepository.record(
            context,
            EventKind.SmsCode,
            codeSource(context, company, sender, fromMail),
            code,
            ruleName = ruleMatch?.rule?.name?.takeIf { it.isNotBlank() },
            // 双卡机器上记下是哪张卡收的：-1（不知道）存成 null，记录里就不显示卡号
            simSlot = simSlot.takeIf { it >= 0 },
        )
        // 先注入：注入走一次有序广播，正常几十毫秒就回来了，拿到结果才知道该不该弹通知
        val filled = if (autoFill) {
            val outcome = PrivilegedClipboard.requestInject(
                context,
                code,
                settings.readSmsCodeFillDelay(),
                settings.readSmsCodeBlockedApps(),
                charDelay = settings.readSmsCodeCharDelay(),
                submit = settings.readSmsCodeAutoSubmit(),
            )
            // 成没成、为什么没成，都记一笔：诊断页要能回答「这次为什么没填进去」，
            // 只说「失败」等于什么都没说
            SmsCodeFillProbe.record(context, outcome.reason)
            outcome.accepted
        } else {
            false
        }
        // 三条路都断了就退一步写剪贴板：既没填进去、也没按设置写剪贴板，而通知根本发不出去
        // （整个 App 的通知被关，或验证码渠道被关）。这时超级岛也出不来，用户能看到的只剩
        // 活动记录——得主动打开 App 才找得到码，体感就是「验证码没来」。
        // 写剪贴板是这里唯一还能把码递到用户手里的手段，而且是临时的，复制别的东西就覆盖了。
        val deliverable = AppNotificationChannels.canDeliver(
            context,
            if (fromMail) AppNotificationChannels.MAIL_CODE else AppNotificationChannels.SMS_CODE,
        )
        if (shouldFallbackToClipboard(filled, copied, deliverable)) {
            copied = PrivilegedClipboard.write(context, code)
            HyperLog.d(TAG, "notification undeliverable, fallback to clipboard copied=$copied")
        }
        // 活动记录就是验证码的唯一历史：来源和码都在那一条 EventEntry 里，
        // 再单独存一张记录表等于把同一件事写两遍，清空时还得记得清第三处。
        // 填进去了就什么都不发。用户不用再被通知一次，多一条横幅只会跟着短信那条一起
        // 挡住输入框；顺手把上一条没消的也撤掉。
        if (filled) {
            // 只撤「挂着的就是这条码」的那条通知：通知只有一个 id，短信和邮件共用，
            // 无脑撤会把另一条还没用的码一起撤掉
            SmsCodeNotifier.cancelAfterFill(context, code)
        } else {
            SmsCodeNotifier.show(
                context,
                code,
                sourceName(context, sender, fromMail),
                company,
                settings.readSmsCodeNotifyMinutes(),
                // 没开写剪贴板时才用超级岛：开了的话普通通知已经带「填入」，够了；
                // 通知都发不出去时也不必再套岛的样式
                island = deliverable && !writeClipboard &&
                    settings.readSmsCodeIsland() && MiuiDevice.supportsFocusNotification(),
                // 没复制成功就别在文案里说「已复制」
                clipboardWritten = copied,
                channel = if (fromMail) AppNotificationChannels.MAIL_CODE else AppNotificationChannels.SMS_CODE,
            )
        }
        // 删短信放在这里：码已经进了剪贴板 / 输入框 / 通知，删掉原件不再影响用户拿到码。
        // 邮箱来源没有「短信」可删，直接从源头排除
        if (!fromMail) SmsDeleter.requestDelete(context, sender, timestampMillis, body)
    }

    /**
     * 记一条「图片里有码但没认出来」。
     *
     * 邮箱正文只有一张图时，提取器自然什么都拿不到——用户看到的现象是「验证码没来」，
     * 而 App 里一点痕迹都没有，光看日志根本不知道错过了哪封。所以这里补一条活动记录，
     * 让「图片码」从沉默失败变成可见事件。
     *
     * 限流和普通「未识别」分开记（key 前缀 `ocr:`）：两者本来就可能是同一封邮件的两次尝试，
     * 但用户更需要看到「这封是图码」，别被普通的未识别记录挤掉。
     */
    fun recordImageMiss(context: Context, sender: String, detail: String = "") {
        val settings = SettingsRepository(context)
        if (!settings.readMailCodeEnabled()) return
        // 限流按「具体哪一封」算：不同发件人的图码邮件互不占用名额，
        // 否则用户刚错过一封就该看到一条，结果被同来源的另一封挤掉了
        val who = detail.ifBlank { sender }
        if (!SmsCodeDeduplicator.acceptMiss("ocr:$who", SystemClock.elapsedRealtime())) return
        val source = sourceName(context, sender, true)
        // 展示文案走资源，「这是不是图片码」由 imageMiss 字段承载：文案换语言不影响筛选和计数
        val title = if (detail.isBlank()) {
            context.getString(R.string.event_image_miss, source)
        } else {
            context.getString(R.string.event_image_miss_detail, source, detail)
        }
        EventLogRepository.record(context, EventKind.SmsCode, title, imageMiss = true)
    }

    /**
     * 记一条「邮件收到了，但已经过期，没有派发」。
     *
     * 轮询被系统掐掉、手机长时间深度省电之后再恢复时，收件箱里那批码早就过了新鲜期。
     * 派发出去只会让用户拿着废码反复填错，所以不发；但也不能什么都不留——否则用户在首页和
     * 活动记录里看到的是「什么都没发生」，实际是「收到了，只是晚了」。这条记录进的就是
     * 「未识别」筛选，排查时能立刻分清「没收到」和「收晚了」。
     *
     * 一次轮询只记一条（带上封数和最久的时长），不是每封记一条：同一批过期邮件的成因是同一个。
     */
    fun recordStaleMail(context: Context, sender: String, count: Int, oldestAgeMillis: Long) {
        if (count <= 0) return
        if (!SettingsRepository(context).readMailCodeEnabled()) return
        val source = sourceName(context, sender, true)
        val age = if (oldestAgeMillis > 0) {
            context.getString(R.string.sms_record_stale_age, formatAge(context, oldestAgeMillis))
        } else {
            ""
        }
        EventLogRepository.record(
            context,
            EventKind.SmsCode,
            context.getString(R.string.sms_record_stale, count, age, source),
        )
    }

    /** 发送方尾号：号码留后四位，106 这类长号也够定位，同时不至于把整个号码写进记录。 */
    private fun senderTail(context: Context, sender: String): String {
        val digits = sender.filter { it.isDigit() }
        if (digits.isEmpty()) return context.getString(R.string.sms_sender_unknown)
        return context.getString(R.string.sms_sender_tail, digits.takeLast(4))
    }

    /** 邮箱来源本来就是一个名字（「QQ邮箱」），再做尾号处理只会变成「未知号码」。 */
    private fun sourceName(context: Context, sender: String, fromMail: Boolean): String =
        if (fromMail) {
            sender.ifBlank { context.getString(R.string.sms_source_mail_fallback) }
        } else {
            senderTail(context, sender)
        }

    /** 活动记录里的来源：优先用短信签名解析出的公司，没有就退到发送方。 */
    private fun codeSource(context: Context, company: String, sender: String, fromMail: Boolean): String =
        company.ifBlank { sourceName(context, sender, fromMail) }
}

/** 距今多久的分档：只算数值，文案交给资源，英文界面才不会冒出「42 分钟」。 */
internal enum class AgeBucket { JustNow, Minutes, Hours, Days }

internal data class AgeParts(val bucket: AgeBucket, val value: Long = 0)

/**
 * 把时长换算成「不到 1 分钟 / 42 分钟 / 3 小时 / 2 天」里的档位与数值。
 *
 * 原来这里直接拼中文串，单测也只能按中文断言，界面切成英文时会漏出中文单位。
 * 现在只负责分档，界面按 [AgeBucket] 取对应资源。
 */
internal fun ageParts(millis: Long): AgeParts {
    val minutes = millis / 60_000
    return when {
        // 时间未知（0）或未来时间（时钟不准）都不该算出负数
        millis <= 0 || minutes < 1 -> AgeParts(AgeBucket.JustNow)
        minutes < 60 -> AgeParts(AgeBucket.Minutes, minutes)
        minutes < 60 * 24 -> AgeParts(AgeBucket.Hours, minutes / 60)
        else -> AgeParts(AgeBucket.Days, minutes / (60 * 24))
    }
}

/** 把档位套成当前语言的文案。 */
internal fun formatAge(context: Context, millis: Long): String {
    val parts = ageParts(millis)
    return when (parts.bucket) {
        AgeBucket.JustNow -> context.getString(R.string.age_just_now)
        AgeBucket.Minutes -> context.getString(R.string.age_minutes, parts.value)
        AgeBucket.Hours -> context.getString(R.string.age_hours, parts.value)
        AgeBucket.Days -> context.getString(R.string.age_days, parts.value)
    }
}
