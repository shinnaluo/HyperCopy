package io.github.hypercopy.sms

import io.github.hypercopy.HyperLog.TAG
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.clipboard.AppClipboard
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 把验证码塞进剪贴板，或者直接敲进当前输入框。
 *
 * 注入按键只有 system 身份调得动（INJECT_EVENTS），这条必须走 system_server。
 * 写剪贴板则相反：**先让 App 自己写**。剪贴板的所有者身份决定系统弹不弹「已复制」预览浮层——
 * App 身份不弹，system_server 身份会被当成「系统复制」而弹出来，HyperOS 还给那个浮层铺了
 * 一层背景模糊，表现就是填入成功的同时整屏糊掉一片。所以只有在 App 那次确实没写进去时，
 * 才让 system_server 补写（校验见 hook 侧 registerWriteClipboardReceiver）。
 *
 * 调用方必须在**后台线程**执行：注入是异步广播 + 等待结果，主线程上等会卡住广播回调。
 */
object PrivilegedClipboard {

    /** system_server 要走一次广播调度 + 剪贴板服务，800ms 在低端机上偶尔不够。 */
    private const val TIMEOUT_MILLIS = 1_200L

    /** 设置里最多给 5 秒延迟，再长不如让用户点通知上的「填入」。 */
    private const val MAX_INJECT_DELAY_MILLIS = 5_000

    /**
     * 一次键入的结果。
     *
     * [reason] 是 hook 侧写回来的原因码（`ok` / `no_focus` / `sms_foreground` 这些），
     * 拿不到就是空串。带回来是为了让诊断页能回答「为什么这次没填进去」——
     * 只说「失败」等于什么都没说。
     */
    data class InjectOutcome(val accepted: Boolean, val reason: String = "")

    /**
     * @return 是否真的写进剪贴板。App 那次写失败时由 system_server 补写。
     *
     * 先自己写、自己读回来比对：对上了就直接返回，省掉一次跨进程广播往返（约 1.2s）。
     * 短信链路整个跑在 `goAsync` 的 10 秒窗口里，这一步能实打实腾出余量；
     * 读不回来说明真没写进去，才让 system_server 补。
     */
    fun write(context: Context, text: String): Boolean {
        if (text.isEmpty()) return false
        AppClipboard.write(context, text, Config.CLIP_LABEL_SMS_CODE, sensitive = true)
        if (AppClipboard.read(context) == text) {
            SmsCodeClipboardExpiry.schedule(context, text)
            return true
        }
        val written = verifyBySystemServer(context, text)
        if (written) SmsCodeClipboardExpiry.schedule(context, text)
        return written
    }

    /**
     * @param delayMillis 注入前等多久，给刚打开、输入框还没出现的页面留时间。
     * @param blockedApps 这些应用在前台时不注入，只保留复制；手动触发时传空集合。
     * @param manual 用户主动点了「填入」。true 时 hook 侧跳过短信前台与排除名单两道判断。
     * @param charDelay 字符之间的间隔毫秒数，0 表示连着打完。
     * @param submit 打完是否按一次回车提交；hook 侧还会再确认一次「是不是验证码框」。
     * @return 是否把按键注入请求交给了 system_server，以及失败原因。实际能不能落进输入框要看当时焦点。
     */
    fun requestInject(
        context: Context,
        text: String,
        delayMillis: Int = 0,
        blockedApps: Set<String> = emptySet(),
        manual: Boolean = false,
        charDelay: Int = 0,
        submit: Boolean = false,
    ): InjectOutcome {
        if (text.isEmpty()) return InjectOutcome(false, "")
        val wait = delayMillis.coerceIn(0, MAX_INJECT_DELAY_MILLIS)
        // 逐字符间隔会把整条链拖长：6 位码按 200ms 走就多 1.2 秒，
        // 等待窗口得跟着放宽，否则我们这边先超时、那边还在正常打字
        val budget = TIMEOUT_MILLIS + wait + charDelay.coerceAtLeast(0).toLong() * text.length
        val result = sendOrdered(
            context,
            Config.ACTION_INJECT_TEXT,
            text,
            delay = wait,
            blocked = blockedApps.joinToString(","),
            manual = manual,
            charDelay = charDelay,
            submit = submit,
            timeoutMillis = budget,
        )
        return InjectOutcome(result.ok, result.reason)
    }

    /**
     * 用户在记录页点了一条验证码：只写本机剪贴板，当作普通复制。
     *
     * 不走 system_server——这是用户主动的一次复制，不需要「App 写不进去时补写」那套兜底。
     *
     * @return 剪贴板里读回来确实是这段文字才算成功；后台写可能被系统静默丢掉，
     * 不校验就会对着没写进去的结果弹「已复制」。
     */
    fun copyLocally(context: Context, text: String): Boolean {
        val copied = AppClipboard.copyVerified(
            context = context,
            text = text,
            label = Config.CLIP_LABEL_SMS_CODE,
            sensitive = true,
        )
        if (copied) SmsCodeClipboardExpiry.schedule(context, text)
        return copied
    }

    /** 让 system_server 读回来确认一次；内容对不上说明 App 那次没写进去，它才补写。 */
    private fun verifyBySystemServer(context: Context, text: String): Boolean {
        return sendOrdered(context, Config.ACTION_WRITE_CLIPBOARD, text).ok
    }

    /** 有条广播的结果：接收方是否接受，以及它写回到 resultData 上的原因。 */
    private data class OrderedResult(val ok: Boolean, val reason: String = "")

    /**
     * 发一条定向到 system_server 的有序广播，同步等它的结果。
     *
     * 这里**故意不传 receiverPermission**。那个参数要求「接收方」持有该权限，而 system_server
     * 从来没有申请过本模块的签名权限，传了就投递不出去——表现就是广播静默超时、剪贴板始终为空。
     * 防伪造交给接收端：hook 侧注册 receiver 时带了 broadcastPermission，只有持有签名权限的
     * 发送方（也就是本应用）能把广播发进去，第三方应用发不进。
     */
    private fun sendOrdered(
        context: Context,
        action: String,
        text: String,
        delay: Int = 0,
        blocked: String = "",
        manual: Boolean = false,
        charDelay: Int = 0,
        submit: Boolean = false,
        timeoutMillis: Long = TIMEOUT_MILLIS,
    ): OrderedResult {
        val latch = CountDownLatch(1)
        var accepted = false
        var reason = ""
        val resultReceiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context, intent: Intent) {
                accepted = resultCode == Activity.RESULT_OK
                // 接收方把「为什么没成」写在这里；写剪贴板那条不带原因，取到空串也正常
                reason = runCatching { resultData }.getOrNull().orEmpty()
                latch.countDown()
            }
        }
        val sent = runCatching {
            context.applicationContext.sendOrderedBroadcast(
                Intent(action)
                    // receiver 注册在 system_server 的 Context 上，包名就是 android
                    .setPackage("android")
                    .putExtra(Config.EXTRA_CLIP_TEXT, text)
                    .putExtra(Config.EXTRA_INJECT_DELAY, delay)
                    .putExtra(Config.EXTRA_INJECT_BLOCKED, blocked)
                    .putExtra(Config.EXTRA_INJECT_MANUAL, manual)
                    .putExtra(Config.EXTRA_INJECT_CHAR_DELAY, charDelay)
                    .putExtra(Config.EXTRA_INJECT_SUBMIT, submit)
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
                null,
                resultReceiver,
                null,
                Activity.RESULT_CANCELED,
                null,
                null,
            )
        }.onFailure { HyperLog.d(TAG, "send $action failed", it) }.isSuccess
        if (!sent) return OrderedResult(false)
        val completed = latch.await(timeoutMillis, TimeUnit.MILLISECONDS)
        if (!completed) HyperLog.d(TAG, "$action timed out")
        return OrderedResult(accepted, reason)
    }
}