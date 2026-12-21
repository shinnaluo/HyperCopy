package io.github.hypercopy.sms

import android.content.Context
import android.os.SystemClock
import io.github.hypercopy.R
import io.github.hypercopy.data.events.EventEntry
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.settings.SettingsRepository

/**
 * 每收到一条短信就在记录里留一条，不管里面有没有验证码。
 *
 * 以前短信只有「提取到码」才留痕，用户想问「刚才那条短信到底来没来」只能进系统短信应用翻，
 * 而且认不出码的那种连痕迹都没有。这条记录补的就是这块空白。
 *
 * 和 [SmsCodeDispatcher] 的两条关系必须说清楚：
 * - 只记短信本身，不做任何提取判断，所以它不受「识别到码没有」影响；
 * - 但跟着验证码总开关一起关：用户把整个短信功能关掉以后，还继续存正文是越界。
 */
object SmsInboxRecorder {

    /**
     * 同一条短信可能在几毫秒内到两次：一次是系统广播（[SmsCodeReceiver]），
     * 一次是 system_server 里 hook 转发过来的（[SmsCodeBridgeReceiver]）。
     * 两条入口都不能少（hook 没装时只剩前者），去重只能放在这里。
     */
    private const val DEDUP_WINDOW_MILLIS = 3_000L

    private var lastKey: String? = null
    private var lastAt: Long = 0L

    /** 记一条短信。正文只留 [EventEntry.BODY_LIMIT] 字的摘要，号码只留尾号。 */
    @Synchronized
    fun record(context: Context, body: String, sender: String) {
        val text = body.trim()
        if (text.isEmpty()) return
        if (!SettingsRepository(context).readSmsCodeEnabled()) return

        val key = sender + '\u0000' + text
        val now = SystemClock.elapsedRealtime()
        if (key == lastKey && now - lastAt < DEDUP_WINDOW_MILLIS) return
        lastKey = key
        lastAt = now

        EventLogRepository.record(
            context = context,
            kind = EventKind.Sms,
            // detail 是列表里那一行摘要：换行压成空格，否则一条多行短信会把行高撑开
            detail = text.replace(Regex("\\s+"), " ").take(EventEntry.BODY_LIMIT),
            source = senderLabel(context, sender),
            body = text,
        )
    }

    /** 号码只留后四位：记录页不该变成一个能看到完整号码的地方。 */
    private fun senderLabel(context: Context, sender: String): String {
        val digits = sender.filter { it.isDigit() }
        if (digits.isEmpty()) return context.getString(R.string.sms_sender_unknown)
        return context.getString(R.string.sms_sender_tail, digits.takeLast(4))
    }
}
