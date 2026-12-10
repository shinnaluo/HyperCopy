package io.github.hypercopy.sms

import android.content.Context
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.settings.SettingsRepository

/**
 * 一条短信的完整处理链：提取 → 去重 → 写剪贴板 → 记一笔 → 弹通知 →（可选）填入。
 *
 * 写到剪贴板和自动填入是两条独立的开关，各自互不影响；
 * 填入方式分「一次性粘贴」和「逐字键入」，前者快，后者对分格框更稳。
 *
 * 提取不到就静默返回。垃圾短信远多于验证码短信，每条都弹「提取失败」只会让人把通知关掉。
 */
object SmsCodeDispatcher {
    private const val TAG = "HyperCopy"
    private const val DUPLICATE_WINDOW_MILLIS = 30_000L

    private var lastCode = ""
    private var lastHandledAt = 0L

    fun dispatch(context: Context, body: String, sender: String) {
        if (body.isBlank()) return
        val settings = SettingsRepository(context)
        if (!settings.readSmsCodeEnabled()) return

        val code = SmsCodeExtractor.extract(
            body,
            SmsCodeExtractor.parseKeywords(settings.readSmsCodeKeywords()),
            SmsCodeExtractor.parsePattern(settings.readSmsCodePattern()),
        ) ?: return
        val now = System.currentTimeMillis()
        // 同一条短信会从系统广播和 system_server 转发两条路进来，只处理第一条
        if (code == lastCode && now - lastHandledAt < DUPLICATE_WINDOW_MILLIS) return
        lastCode = code
        lastHandledAt = now

        val writeClipboard = settings.readSmsCodeClipboard()
        val autoFill = settings.readSmsCodeAutoFill()
        val fillMode = settings.readSmsCodeFillMode()

        // 粘贴模式靠剪贴板里那次 Ctrl+V，就算关掉了「写入剪贴板」也得先把码放进去
        val needClipboard = writeClipboard || (autoFill && fillMode == Config.SMS_CODE_FILL_PASTE)
        val copied = if (needClipboard) PrivilegedClipboard.write(context, code) else false
        HyperLog.d(TAG, "sms code extracted len=${code.length}, copied=$copied, mode=$fillMode")
        EventLogRepository.record(
            context,
            EventKind.SmsCode,
            detail(sender, code, writeClipboard, copied, autoFill, fillMode),
        )
        // 先注入：注入走一次有序广播，正常几十毫秒就回来了，拿到结果才知道该不该弹通知
        val filled = if (autoFill) {
            PrivilegedClipboard.requestInject(
                context,
                code,
                fillMode,
                settings.readSmsCodeFillDelay(),
                settings.readSmsCodeBlockedApps(),
            )
        } else {
            false
        }
        // 填进去了就什么都不发。用户不用再被通知一次，多一条横幅只会跟着短信那条一起
        // 挡住输入框；顺手把上一条没消的也撤掉。
        if (filled) {
            SmsCodeNotifier.cancel(context)
        } else {
            SmsCodeNotifier.show(context, code, sender)
        }
    }

    /** 活动记录里不写完整验证码，只留位数和末两位。 */
    private fun detail(
        sender: String,
        code: String,
        writeClipboard: Boolean,
        copied: Boolean,
        autoFill: Boolean,
        fillMode: String,
    ): String {
        val source = if (sender.isBlank()) "SMS" else sender
        val copyState = when {
            !writeClipboard -> "off"
            copied -> "ok"
            else -> "fail"
        }
        val fillState = when {
            !autoFill -> "none"
            fillMode == Config.SMS_CODE_FILL_PASTE -> "paste"
            else -> "type"
        }
        return "$source · ${code.length}位 · ${SmsCodeExtractor.mask(code)} · copy:$copyState · fill:$fillState"
    }
}