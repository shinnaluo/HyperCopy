package io.github.hypercopy.sms

import android.content.Context
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.settings.SettingsRepository

/**
 * 一条短信的完整处理链：提取 → 去重 → 写剪贴板 → 记一笔 → 弹通知 →（可选）自动键入。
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

        val code = SmsCodeExtractor.extract(body) ?: return
        val now = System.currentTimeMillis()
        // 同一条短信会从系统广播和 system_server 转发两条路进来，只处理第一条
        if (code == lastCode && now - lastHandledAt < DUPLICATE_WINDOW_MILLIS) return
        lastCode = code
        lastHandledAt = now

        val copied = PrivilegedClipboard.write(context, code)
        HyperLog.d(TAG, "sms code extracted length=${code.length}, copied=$copied")
        EventLogRepository.record(context, EventKind.SmsCode, detail(sender, code, copied))
        SmsCodeNotifier.show(context, code, sender)
        if (settings.readSmsCodeAutoFill()) {
            PrivilegedClipboard.requestInject(context, code)
        }
    }

    /** 活动记录里不写完整验证码，只留位数和末两位。 */
    private fun detail(sender: String, code: String, copied: Boolean): String {
        val source = if (sender.isBlank()) "SMS" else sender
        val state = if (copied) "copied" else "manual"
        return "$source · ${code.length} 位 · ${SmsCodeExtractor.mask(code)} · $state"
    }
}