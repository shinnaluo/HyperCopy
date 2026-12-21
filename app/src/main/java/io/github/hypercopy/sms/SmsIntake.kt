package io.github.hypercopy.sms

import android.content.Context
import android.os.SystemClock
import io.github.hypercopy.R
import io.github.hypercopy.data.block.BlockAction
import io.github.hypercopy.data.block.BlockTarget
import io.github.hypercopy.data.block.SmsBlockMatcher
import io.github.hypercopy.data.block.SmsBlockRepository
import io.github.hypercopy.data.events.EventEntry
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.settings.SettingsRepository

/**
 * 短信进门处的唯一一道闸：拦截判定 → 记一条 → 决定要不要继续走验证码。
 *
 * 以前短信只有「提取验证码」这一条路，黑名单根本没有落脚点，用户想不看某类短信
 * 只能去系统短信应用里单独设。这里把「先看要不要拦」摆在提取之前，判定失败（正则写错）
 * 一律按放行处理——宁可漏拦一条，也不能因为一条坏规则把正常验证码挡掉。
 *
 * 和 [SmsCodeDispatcher] 的关系：这里只管「进来的是不是垃圾、要不要记」，提取仍然归它。
 */
object SmsIntake {

    /**
     * 同一条短信可能在几毫秒内到两次：一次是系统广播（[SmsCodeReceiver]），
     * 一次是 system_server 里 hook 转发过来的（[SmsCodeBridgeReceiver]）。
     * 两条入口都不能少（hook 没装时只剩前者），去重只能放在这里。
     */
    private const val DEDUP_WINDOW_MILLIS = 3_000L

    private var lastKey: String? = null
    private var lastAt: Long = 0L

    /**
     * 处理一条进来的短信，返回是否需要继续走验证码派发。
     *
     * 返回 false 只有一种情况：命中黑名单且规则动作是「不处理」。其余一律 true——
     * 包括拦截总开关关着、白名单放行、规则写错。
     */
    @Synchronized
    fun handle(context: Context, body: String, sender: String): Boolean {
        val text = body.trim()
        if (text.isEmpty()) return false
        if (!SettingsRepository(context).readSmsCodeEnabled()) return false

        val key = sender + '\u0000' + text
        val now = SystemClock.elapsedRealtime()
        if (key == lastKey && now - lastAt < DEDUP_WINDOW_MILLIS) return false
        lastKey = key
        lastAt = now

        val config = SmsBlockRepository(context).read()
        val hit = SmsBlockMatcher.match(config, sender, text)
        if (hit != null) {
            EventLogRepository.record(
                context = context,
                kind = EventKind.Block,
                detail = context.getString(
                    R.string.block_record_detail,
                    targetLabel(context, hit.rule.target),
                    hit.rule.pattern,
                ),
                source = senderLabel(context, sender),
                // 被拦的正文照样留摘要：用户要判断「拦得对不对」，只能靠这条内容
                body = text,
            )
            return hit.action != BlockAction.Skip
        }

        EventLogRepository.record(
            context = context,
            kind = EventKind.Sms,
            // detail 是列表里那一行摘要：换行压成空格，否则一条多行短信会把行高撑开
            detail = text.replace(Regex("\\s+"), " ").take(EventEntry.BODY_LIMIT),
            source = senderLabel(context, sender),
            body = text,
        )
        return true
    }

    private fun targetLabel(context: Context, target: BlockTarget): String = context.getString(
        when (target) {
            BlockTarget.Sender -> R.string.block_target_sender
            BlockTarget.Segment -> R.string.block_target_segment
            BlockTarget.SenderRegex -> R.string.block_target_sender_regex
            BlockTarget.ContentRegex -> R.string.block_target_content_regex
        },
    )

    /** 号码只留后四位：记录页不该变成一个能看到完整号码的地方。 */
    private fun senderLabel(context: Context, sender: String): String {
        val digits = sender.filter { it.isDigit() }
        if (digits.isEmpty()) return context.getString(R.string.sms_sender_unknown)
        return context.getString(R.string.sms_sender_tail, digits.takeLast(4))
    }
}
