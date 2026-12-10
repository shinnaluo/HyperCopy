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
 * - 写剪贴板：App 在后台 setPrimaryClip 会被 Android 10+ 拦，系统进程不受这个限制；
 * - 注入按键：只有 system 身份调得动 InputManager.injectInputEvent，App 侧没有这个权限。
 *
 * 调用方必须在**后台线程**执行：这两条都是有序广播 + 等待结果，主线程上等会卡住广播回调。
 */
object PrivilegedClipboard {
    private const val TAG = "HyperCopy"
    private const val TIMEOUT_MILLIS = 800L

    /** @return 是否真的写进剪贴板。system_server 通道失败时回退到 App 自己写（前台场景可用）。 */
    fun write(context: Context, text: String): Boolean {
        if (text.isEmpty()) return false
        if (writeBySystemServer(context, text)) return true
        return writeLocally(context, text)
    }

    /** @return 是否把按键注入请求交给了 system_server。实际能不能落进输入框要看当时焦点。 */
    fun requestInject(context: Context, text: String): Boolean {
        if (text.isEmpty()) return false
        return sendOrdered(context, Config.ACTION_INJECT_TEXT, Config.PERMISSION_INJECT_TEXT, text)
    }

    private fun writeBySystemServer(context: Context, text: String): Boolean {
        return sendOrdered(context, Config.ACTION_WRITE_CLIPBOARD, Config.PERMISSION_WRITE_CLIPBOARD, text)
    }

    private fun sendOrdered(context: Context, action: String, permission: String, text: String): Boolean {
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
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
                permission,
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

    private fun writeLocally(context: Context, text: String): Boolean {
        return runCatching {
            val manager = context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            manager.setPrimaryClip(ClipData.newPlainText(Config.CLIP_LABEL_SMS_CODE, text))
        }.onFailure { HyperLog.d(TAG, "local clipboard write failed", it) }.isSuccess
    }
}