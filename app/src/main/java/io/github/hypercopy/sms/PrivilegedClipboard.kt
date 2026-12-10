package io.github.hypercopy.sms

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.PersistableBundle
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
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
    private const val TAG = "HyperCopy"

    /** system_server 要走一次广播调度 + 剪贴板服务，800ms 在低端机上偶尔不够。 */
    private const val TIMEOUT_MILLIS = 1_200L

    /** 设置里最多给 5 秒延迟，再长不如让用户点通知上的「填入」。 */
    private const val MAX_INJECT_DELAY_MILLIS = 5_000

    /**
     * @return 是否真的写进剪贴板。App 那次写失败时由 system_server 补写。
     *
     * 先自己写、自己读回来比对：对上了就直接返回，省掉一次跨进程广播往返（约 1.2s）。
     * 短信链路整个跑在 `goAsync` 的 10 秒窗口里，这一步能实打实腾出余量；
     * 读不回来说明真没写进去，才让 system_server 补。
     */
    fun write(context: Context, text: String): Boolean {
        if (text.isEmpty()) return false
        writeLocally(context, text)
        if (readLocally(context) == text) return true
        return verifyBySystemServer(context, text)
    }

    /**
     * @param delayMillis 注入前等多久，给刚打开、输入框还没出现的页面留时间。
     * @param blockedApps 这些应用在前台时不注入，只保留复制；手动触发时传空集合。
     * @param manual 用户主动点了「填入」。true 时 hook 侧跳过短信前台与排除名单两道判断。
     * @return 是否把按键注入请求交给了 system_server。实际能不能落进输入框要看当时焦点。
     */
    fun requestInject(
        context: Context,
        text: String,
        delayMillis: Int = 0,
        blockedApps: Set<String> = emptySet(),
        manual: Boolean = false,
    ): Boolean {
        if (text.isEmpty()) return false
        val wait = delayMillis.coerceIn(0, MAX_INJECT_DELAY_MILLIS)
        return sendOrdered(
            context,
            Config.ACTION_INJECT_TEXT,
            text,
            delay = wait,
            blocked = blockedApps.joinToString(","),
            manual = manual,
            timeoutMillis = TIMEOUT_MILLIS + wait,
        )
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
        if (text.isEmpty()) return false
        writeLocally(context, text)
        return readLocally(context) == text
    }

    /** 读回剪贴板当前文本，用来验证刚写进去的内容真的在。 */
    private fun readLocally(context: Context): String? {
        val text = runCatching {
            val manager = context.applicationContext
                .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = manager.primaryClip
            if (clip == null || clip.itemCount == 0) {
                null
            } else {
                clip.getItemAt(0).coerceToText(context.applicationContext)?.toString()
            }
        }.onFailure { HyperLog.d(TAG, "local clipboard read failed", it) }.getOrNull()
        return text
    }

    /** 让 system_server 读回来确认一次；内容对不上说明 App 那次没写进去，它才补写。 */
    private fun verifyBySystemServer(context: Context, text: String): Boolean {
        return sendOrdered(context, Config.ACTION_WRITE_CLIPBOARD, text)
    }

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
        timeoutMillis: Long = TIMEOUT_MILLIS,
    ): Boolean {
        val latch = CountDownLatch(1)
        var accepted = false
        val resultReceiver = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context, intent: Intent) {
                accepted = resultCode == Activity.RESULT_OK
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
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
                null,
                resultReceiver,
                null,
                Activity.RESULT_CANCELED,
                null,
                null,
            )
        }.onFailure { HyperLog.d(TAG, "send $action failed", it) }.isSuccess
        if (!sent) return false
        val completed = latch.await(timeoutMillis, TimeUnit.MILLISECONDS)
        if (!completed) HyperLog.d(TAG, "$action timed out")
        return accepted
    }

    /**
     * App 自己写剪贴板，所有权留在 App 这边，系统不会当成「系统复制」去弹预览浮层。
     *
     * 后台调用不会抛异常、也不保证真写进去，所以这里不读回校验——读回的确认交给
     * system_server 那次 [verifyBySystemServer]，它读得到、内容不对才补写。
     */
    private fun writeLocally(context: Context, text: String) {
        runCatching {
            val manager = context.applicationContext
                .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            manager.setPrimaryClip(smsCodeClip(text))
        }.onFailure { HyperLog.d(TAG, "local clipboard write failed", it) }
    }
}

/**
 * 构造验证码的 ClipData，顺带打上「敏感内容」标记。
 *
 * 系统剪贴板浮层遇到敏感内容就不再显示正文，少一道把内容摊在锁屏和横幅上的风险，
 * 部分 HyperOS 版本也会因此不去拼那段预览。
 */
private fun smsCodeClip(text: String): ClipData {
    val clip = ClipData.newPlainText(Config.CLIP_LABEL_SMS_CODE, text)
    runCatching {
        clip.description.extras = PersistableBundle().apply { putBoolean(KEY_IS_SENSITIVE, true) }
    }
    return clip
}

/** 与 ClipDescription.EXTRA_IS_SENSITIVE 取值一致。 */
private const val KEY_IS_SENSITIVE = "android.extra.IS_SENSITIVE"