package io.github.hypercopy.sms

import io.github.hypercopy.HyperLog
import io.github.hypercopy.HyperLog.TAG
import android.content.Context
import android.os.Handler
import android.os.Looper
import io.github.hypercopy.clipboard.AppClipboard

/**
 * 验证码在剪贴板里不该长住。
 *
 * 短信/邮件验证码是一次性凭证，有效期通常 5 分钟，但复制进剪贴板后不会自己消失：
 * 有的输入法、剪贴板历史、跨设备同步会把最近复制的内容读走，锁屏和解锁后都能看到。
 * 我们写进去时已经带了敏感标记（系统浮层不展示正文），但内容本身还躺在剪贴板里。
 *
 * 做法很简单：写入成功时挂一个延时清理，到点时**先读回**——如果剪贴板已经不是这条码了
 * （用户复制了别的东西，或者别的 App 写了内容），就什么都不做，绝不误删用户的新内容。
 *
 * 只在进程存活期间有效。进程被杀就没人清了，这是刻意接受的代价：为了清一条验证码去注册
 * 闹钟/AlarmManager，代价和副作用都远大于收益。
 */
object SmsCodeClipboardExpiry {

    /** 给用户留够手动粘贴的时间，又不会跨过大多数验证码的有效期。 */
    const val TTL_MILLIS = 120_000L

    private val handler by lazy { Handler(Looper.getMainLooper()) }

    /**
     * 到点该不该清。抽成纯函数是为了能直接单测——剪贴板读写没法在 JVM 单测里跑。
     *
     * 判据只有一条：剪贴板现在的内容**还是**当初那条码。不是就不动。
     */
    fun shouldClear(current: String?, expected: String): Boolean =
        expected.isNotEmpty() && current == expected

    /** 写入成功后调用；失败或不写入的路径不要调，免得清掉用户的正常内容。 */
    fun schedule(context: Context, code: String) {
        if (code.isEmpty()) return
        val app = context.applicationContext
        runCatching {
            handler.postDelayed({
                runCatching {
                    if (!shouldClear(AppClipboard.read(app), code)) return@runCatching
                    AppClipboard.clear(app)
                    HyperLog.d(TAG, "sms code expired in clipboard, cleared")
                }.onFailure { HyperLog.d(TAG, "clear expired sms code failed", it) }
            }, TTL_MILLIS)
        }.onFailure { HyperLog.d(TAG, "schedule sms code expiry failed", it) }
    }
}
