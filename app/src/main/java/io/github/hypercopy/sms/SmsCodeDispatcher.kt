package io.github.hypercopy.sms

import android.content.Context
import io.github.hypercopy.HyperLog
import io.github.hypercopy.MiuiDevice
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.settings.SettingsRepository

/**
 * 一条短信的完整处理链：提取 → 去重 → 写剪贴板 → 记一笔 → 弹通知 →（可选）填入。
 *
 * 写到剪贴板和自动填入是两条独立的开关，各自互不影响。填入一律逐字键入：
 * 一次性粘贴会拉起 HyperOS 的剪贴板浮层，那层浮层在真机上会把系统界面带崩，这条路已废弃。
 *
 * 提取不到就静默返回。但「命中了关键词却没认出码」会留一条活动记录——这是判断要不要
 * 上图片识别、要不要扩关键词的唯一依据，不然一直在猜。
 */
object SmsCodeDispatcher {
    private const val TAG = "HyperCopy"

    fun dispatch(context: Context, body: String, sender: String) {
        if (body.isBlank()) return
        val settings = SettingsRepository(context)
        if (!settings.readSmsCodeEnabled()) return

        val keywords = SmsCodeExtractor.parseKeywords(settings.readSmsCodeKeywords())
        val code = SmsCodeExtractor.extract(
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
                SmsCodeDeduplicator.acceptMiss(sender, System.currentTimeMillis())
            ) {
                // 记发送方尾号 + 命中的关键词：不然只知道"某个号码没认出"，无从下手扩规则
                val keyword = SmsCodeExtractor.firstKeyword(body, keywords) ?: "-"
                EventLogRepository.record(
                    context,
                    EventKind.SmsCode,
                    "未识别 · ${senderTail(sender)} · 关键词:$keyword · ${body.length}字",
                )
            }
            return
        }
        val now = System.currentTimeMillis()
        if (!SmsCodeDeduplicator.accept(body, sender, code, now)) {
            HyperLog.d(TAG, "duplicated sms code, skip")
            return
        }

        val company = SmsCodeExtractor.parseCompany(body)
        val writeClipboard = settings.readSmsCodeClipboard()
        val autoFill = settings.readSmsCodeAutoFill()

        val copied = if (writeClipboard) PrivilegedClipboard.write(context, code) else false
        HyperLog.d(TAG, "sms code extracted len=${code.length}, copied=$copied")
        EventLogRepository.record(
            context,
            EventKind.SmsCode,
            detail(sender, code, writeClipboard, copied, autoFill),
        )
        // 先注入：注入走一次有序广播，正常几十毫秒就回来了，拿到结果才知道该不该弹通知
        val filled = if (autoFill) {
            PrivilegedClipboard.requestInject(
                context,
                code,
                settings.readSmsCodeFillDelay(),
                settings.readSmsCodeBlockedApps(),
            )
        } else {
            false
        }
        SmsCodeRecordStore.append(
            context,
            SmsCodeRecord(
                time = now,
                sender = sender,
                company = company,
                code = code,
                copied = copied,
                filled = filled,
            ),
        )
        // 填进去了就什么都不发。用户不用再被通知一次，多一条横幅只会跟着短信那条一起
        // 挡住输入框；顺手把上一条没消的也撤掉。
        if (filled) {
            SmsCodeNotifier.cancel(context)
        } else {
            SmsCodeNotifier.show(
                context,
                code,
                sender,
                company,
                settings.readSmsCodeNotifyMinutes(),
                // 没开写剪贴板时才用超级岛：开了的话普通通知已经带「填入」，够了
                island = !writeClipboard && settings.readSmsCodeIsland() && MiuiDevice.supportsFocusNotification(),
                // 没复制成功就别在文案里说「已复制」
                clipboardWritten = copied,
            )
        }
    }

    /** 发送方尾号：号码留后四位，106 这类长号也够定位，同时不至于把整个号码写进记录。 */
    private fun senderTail(sender: String): String {
        val digits = sender.filter { it.isDigit() }
        if (digits.isEmpty()) return "未知号码"
        return "尾号" + digits.takeLast(4)
    }

    /** 活动记录里不写完整验证码，只留位数和末两位。 */
    private fun detail(
        sender: String,
        code: String,
        writeClipboard: Boolean,
        copied: Boolean,
        autoFill: Boolean,
    ): String {
        val source = if (sender.isBlank()) "SMS" else sender
        val copyState = when {
            !writeClipboard -> "off"
            copied -> "ok"
            else -> "fail"
        }
        val fillState = if (autoFill) "type" else "none"
        return "$source · ${code.length}位 · ${SmsCodeExtractor.mask(code)} · copy:$copyState · fill:$fillState"
    }
}