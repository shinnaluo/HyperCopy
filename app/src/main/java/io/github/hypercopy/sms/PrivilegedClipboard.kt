package io.github.hypercopy.sms

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 把验证码塞进剪贴板，或者直接敲进当前输入框。
 *
 * 两条路都先走 system_server 里的 hook：
 * - 写剪贴板：App 在后台 setPrimaryClip 会被 Android 10+ 静默丢弃，系统进程不受这个限制；
 * - 注入按键：只有 system 身份调得动 InputManager.injectInputEvent，App 侧没有这个权限。
 *
 * 调用方必须在**后台线程**执行：这两条都是有序广播 + 等待结果，主线程上等会卡住广播回调。
 */
object PrivilegedClipboard {
    private const val TAG = "HyperCopy"

    /** system_server 要走一次广播调度 + 剪贴板服务，800ms 在低端机上偶尔不够。 */
    private const val TIMEOUT_MILLIS = 1_200L

    /** @return 是否真的写进剪贴板。system_server 通道失败时回退到 App 自己写（前台场景可用）。 */
    fun write(context: Context, text: String): Boolean {
        if (text.isEmpty()) return false
        if (writeBySystemServer(context, text)) return true
        return writeLocally(context, text)
    }

    /**
     * @param mode [Config.SMS_CODE_FILL_PASTE] 一次性粘贴 / [Config.SMS_CODE_FILL_TYPE] 逐字键入
     * @param keepClipboard 粘贴后是否把验证码留在剪贴板；false 时 system_server 用完会把原内容放回去
     * @return 是否把按键注入请求交给了 system_server。实际能不能落进输入框要看当时焦点。
     */
    fun requestInject(
        context: Context,
        text: String,
        mode: String,
        keepClipboard: Boolean,
    ): Boolean {
        if (text.isEmpty()) return false
        return sendOrdered(context, Config.ACTION_INJECT_TEXT, text, mode, keepClipboard)
    }

    private fun writeBySystemServer(context: Context, text: String): Boolean {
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
        mode: String? = null,
        keepClipboard: Boolean = true,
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
                    .putExtra(Config.EXTRA_INJECT_MODE, mode)
                    .putExtra(Config.EXTRA_KEEP_CLIPBOARD, keepClipboard)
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
        val completed = latch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
        if (!completed) HyperLog.d(TAG, "$action timed out")
        return accepted
    }

    /**
     * App 自己写剪贴板。后台（没有前台 Activity）时 setPrimaryClip 不抛异常、直接丢弃，
     * 所以写完必须读回来比对，否则会把失败报成成功。
     */
    private fun writeLocally(context: Context, text: String): Boolean {
        return runCatching {
            val manager = context.applicationContext
                .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            manager.setPrimaryClip(ClipData.newPlainText(Config.CLIP_LABEL_SMS_CODE, text))
            manager.primaryClip?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)?.text?.toString() == text
        }.onFailure { HyperLog.d(TAG, "local clipboard write failed", it) }.getOrDefault(false)
    }
}