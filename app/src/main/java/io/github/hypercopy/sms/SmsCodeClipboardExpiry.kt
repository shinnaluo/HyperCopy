package io.github.hypercopy.sms

import io.github.hypercopy.HyperLog
import io.github.hypercopy.HyperLog.TAG
import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.clipboard.jump.ClipboardClearAfterJump

/**
 * 验证码在剪贴板里不该长住。
 *
 * 短信/邮件验证码是一次性凭证，有效期通常 5 分钟，但复制进剪贴板后不会自己消失：
 * 有的输入法、剪贴板历史、跨设备同步会把最近复制的内容读走，锁屏和解锁后都能看到。
 * 我们写进去时已经带了敏感标记（系统浮层不展示正文），但内容本身还躺在剪贴板里。
 *
 * 做法很简单：写入成功时挂一个延时清理，到点时**先比对**——如果剪贴板已经不是这条码了
 * （用户复制了别的东西，或者别的 App 写了内容），就什么都不做，绝不误删用户的新内容。
 *
 * 比对不能在自己进程里做：验证码到点时用户几乎一定不在本 App 里，而 Android 10 起后台应用
 * 读剪贴板一律返回 null（`ClipboardService` 按焦点放行）。拿 null 去比当然「不相等」，
 * 于是永远不清——这条清理曾经因此一次都没生效过。现在先交给 system_server 比对（那边读
 * 剪贴板没有任何限制，同「跳转后清空剪贴板」那条路），它够不着时才退回本进程读一次。
 *
 * 只在进程存活期间有效。进程被杀就没人清了，这是刻意接受的代价：为了清一条验证码去注册
 * 闹钟/AlarmManager，代价和副作用都远大于收益。
 */
object SmsCodeClipboardExpiry {

    /** 给用户留够手动粘贴的时间，又不会跨过大多数验证码的有效期。 */
    const val TTL_MILLIS = 120_000L

    /**
     * 到点后的比对要发有序广播、同步等回执（最多 500ms），只能在后台线程上跑：
     * 放主线程会卡住界面，放 `ClipboardManager` 的 binder 调用也一样。
     */
    private val worker by lazy {
        Handler(HandlerThread("hypercopy-sms-clipboard-expiry").apply { start() }.looper)
    }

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
            worker.postDelayed({
                runCatching {
                    // system_server 那边比对：清了、或判定「内容已经换了」都算处理完，
                    // 后者正是这里必须尊重的情况——用户后来复制的不是这条码，不能动
                    if (ClipboardClearAfterJump.clearByLsposed(app, code)) {
                        HyperLog.d(TAG, "sms code expiry handled in system_server")
                        return@runCatching
                    }
                    // 广播够不着（模块没勾选/没生效）才自己来；后台读不到就当看不见，不清
                    val current = runCatching { AppClipboard.read(app) }.getOrNull()
                    if (!shouldClear(current, code)) {
                        HyperLog.d(TAG, "sms code expiry skipped, clipboard unreadable or changed")
                        return@runCatching
                    }
                    AppClipboard.clear(app)
                    HyperLog.d(TAG, "sms code expired in clipboard, cleared")
                }.onFailure { HyperLog.d(TAG, "clear expired sms code failed", it) }
            }, TTL_MILLIS)
        }.onFailure { HyperLog.d(TAG, "schedule sms code expiry failed", it) }
    }
}
