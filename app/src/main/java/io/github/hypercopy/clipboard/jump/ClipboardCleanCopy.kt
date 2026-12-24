package io.github.hypercopy.clipboard.jump

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.HyperLog.TAG
import io.github.hypercopy.data.rules.stripTrackingParams
import io.github.hypercopy.data.settings.SettingsRepository
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * 跳转成功后，把剪贴板里那条带跟踪参数的链接换成洗过的版本。
 *
 * 为什么要写回去：跳转用的是干净链接，剪贴板里却还躺着脏的那条——用户接下来粘贴到聊天框里，
 * 带出去的仍是 `?spm=...&share_token=...` 一长串。既然已经认定这些参数没用，就该只留干净的那一份。
 *
 * 为什么要绕一圈广播：App 在后台既读不到剪贴板、也写不进去（Android 10+），
 * 只有 hook 所在的 system_server 能既比对内容、又把新内容写回去。写回时带自家标签
 * （[Config.CLIP_LABEL_CLEAN]），所以这次写入不会再回流成一次「用户复制」。
 *
 * 三条不做的情况：
 *
 * 1. 没开「剥跟踪参数」——用户明确表示不想动链接，那就不动；
 * 2. 洗完跟原文一样——没什么可写的；
 * 3. 剪贴板已经不是那条链接了——中间来了验证码、或者用户又复制了别的，那不是我们该改的东西。
 */
object ClipboardCleanCopy {

    /** 有序广播的回执速度跟清空那条同量级，等不到就当没写成，剪贴板保持原样。 */
    private const val TIMEOUT_MILLIS = 500L

    /** 单独一条线程：等回执是阻塞的，不能占着调用方的线程，更不能碰主线程。 */
    private val worker by lazy {
        Handler(HandlerThread("hypercopy-clean-copy").apply { start() }.looper)
    }

    /** 跳转成功之后调一次；失败无副作用，剪贴板保持原样。 */
    fun replaceAfterJump(context: Context, original: String) {
        if (original.isBlank()) return
        val appContext = context.applicationContext
        worker.post {
            runCatching {
                val settings = SettingsRepository(appContext).readClipboardSettings()
                if (!settings.stripTrackingParams) return@runCatching
                val clean = stripTrackingParams(original)
                if (clean == original) return@runCatching
                val ok = sendReplace(appContext, original, clean)
                HyperLog.d(TAG, "clean link written back: ok=$ok, len=${clean.length}")
            }.onFailure { HyperLog.d(TAG, "clean link replace failed", it) }
        }
    }

    private fun sendReplace(context: Context, expected: String, replacement: String): Boolean {
        val latch = CountDownLatch(1)
        var replaced = false
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                replaced = resultCode == Activity.RESULT_OK
                latch.countDown()
            }
        }
        return runCatching {
            context.sendOrderedBroadcast(
                Intent(Config.ACTION_REPLACE_CLIPBOARD)
                    .setPackage("android")
                    .putExtra(Config.EXTRA_CLIPBOARD_EXPECTED_TEXT, expected)
                    .putExtra(Config.EXTRA_CLIPBOARD_REPLACE_TEXT, replacement)
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
                Config.PERMISSION_CLEAR_CLIPBOARD,
                receiver,
                // 回执投主线程：这里正卡在 await 上，投到自己的 looper 会永远等不到
                null,
                Activity.RESULT_CANCELED,
                null,
                null,
            )
            latch.await(TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
            replaced
        }.getOrElse { throwable ->
            HyperLog.d(TAG, "replace clipboard broadcast failed", throwable)
            false
        }
    }
}
