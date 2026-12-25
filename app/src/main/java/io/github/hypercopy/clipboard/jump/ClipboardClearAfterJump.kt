package io.github.hypercopy.clipboard.jump

import io.github.hypercopy.HyperLog.TAG
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.clipboard.AppClipboard
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** 跳完清剪贴板时，先试哪条路。 */
internal enum class ClipboardClearPath {
    /** 发给 system_server 的有序广播，由 LSPosed 模块在那边比对并清空。 */
    Lsposed,

    /** 都不通时 App 自己清，能读到内容就比对一下。 */
    AppFallback,
}

/**
 * 清剪贴板的尝试顺序：先让 system_server 那边清，清不掉再自己动手。
 *
 * 收成一张表是为了让顺序可读、可测；以前这段散在几个函数里，看控制流看不出「先哪条后哪条」。
 */
internal fun planClipboardClear(): List<ClipboardClearPath> =
    listOf(ClipboardClearPath.Lsposed, ClipboardClearPath.AppFallback)

/**
 * 跳转失败时要不要把清掉的链接放回去。
 *
 * 「跳转后清空剪贴板」的前提是**跳过去了**：链接已经交给目标 App，剪贴板留着它是脏数据。
 * 但清空发生在启动之前，所以启动失败时剪贴板已经被清成空——用户最需要这条链接的那一刻，
 * 它没了，记录里还写着「启动失败」。这里按结果补一次还原，只在「本来就要求清空」且确实没启动起来时做。
 */
internal fun shouldRestoreClipboardAfterFailure(clearClipboardAfterJump: Boolean, launched: Boolean): Boolean =
    clearClipboardAfterJump && !launched

/**
 * 跳转后清空剪贴板的两条路，以及超时兜底。
 *
 * 从 `PendingJumpCoordinator` 搬出来：那边同时管着入口、通知、候选页、记录，
 * 这里只关心「把这段文字从剪贴板拿掉，且别误伤用户后来复制的东西」。
 */
internal object ClipboardClearAfterJump {

    /** 有序广播的回执一般不慢；超时就当没清成，退到 App 侧。 */
    private const val LSPOSED_TIMEOUT_MILLIS = 500L

    /** 等待和开跑都在后台：主线程上等回执会把界面卡住。回执本身走主线程（见 clearByLsposed）。 */
    private val clearHandler by lazy {
        Handler(HandlerThread("hypercopy-clipboard-clear").apply { start() }.looper)
    }

    /**
     * 清完（或清失败退到 App 侧）再跳；跳转本身不能被清理卡住。
     *
     * [onLaunched] 拿到的是这次到底启动成功没有，由 [launch] 的返回值决定。
     * 主线程上不许等：要等有序广播回执（最多 500ms），整段挪到后台线程，界面不跟着卡。
     */
    fun launchAfterClear(
        context: Context,
        expectedText: String,
        launch: () -> Boolean,
        onLaunched: (Boolean) -> Unit = {},
    ) {
        val appContext = context.applicationContext
        val work = Runnable {
            for (path in planClipboardClear()) {
                when (path) {
                    ClipboardClearPath.Lsposed -> if (clearByLsposed(appContext, expectedText)) {
                        onLaunched(launch())
                        return@Runnable
                    }
                    ClipboardClearPath.AppFallback -> {
                        clearByApp(appContext, expectedText)
                        onLaunched(launch())
                        return@Runnable
                    }
                }
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            clearHandler.post(work)
        } else {
            work.run()
        }
    }

    /**
     * 交给 system_server 比对并清空：内容还是 [expectedText] 才清。
     *
     * 给「跳转后清空」和「验证码到点过期」共用——两处的比对都只能在那里做，App 在后台
     * 读剪贴板一律拿到 null。
     *
     * 必须在**后台线程**调用：内部同步等回执，最多阻塞 [LSPOSED_TIMEOUT_MILLIS]。
     *
     * @return system_server 是否处理了这次请求。**true 不等于「清掉了」**：内容已经换掉时
     * 它也会回 OK（那是不该清的意思），调用方据此停手即可，别再来第二遍。
     */
    internal fun clearByLsposed(context: Context, expectedText: String): Boolean {
        val latch = CountDownLatch(1)
        var cleared = false
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                cleared = resultCode == android.app.Activity.RESULT_OK
                latch.countDown()
            }
        }
        return runCatching {
            context.applicationContext.sendOrderedBroadcast(
                Intent(Config.ACTION_CLEAR_CLIPBOARD)
                    .setPackage("android")
                    // 比对在 system_server 里做：那边读剪贴板不需要任何额外权限，
                    // App 在后台连内容都读不到，没法自己判断该不该清
                    .putExtra(Config.EXTRA_CLIPBOARD_EXPECTED_TEXT, expectedText)
                    .addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
                Config.PERMISSION_CLEAR_CLIPBOARD,
                receiver,
                // 回执必须投到别的 looper：这段代码本身就跑在 clearHandler 上，还正卡在下面的
                // await 里，投过去的回执排在它自己后面永远轮不到执行——每次都等满 500ms 超时，
                // 明明在 system_server 里清成功了也按失败退到 App 侧再清一遍。
                // null = 投主线程；onReceive 只做一次赋值和一次 countDown，放主线程不占时间。
                null,
                android.app.Activity.RESULT_CANCELED,
                null,
                null,
            )
            latch.await(LSPOSED_TIMEOUT_MILLIS, TimeUnit.MILLISECONDS)
            if (cleared) HyperLog.d(TAG, "clipboard cleared by LSPosed") else HyperLog.d(TAG, "LSPosed clipboard clear did not complete")
            cleared
        }.getOrElse { throwable ->
            HyperLog.d(TAG, "LSPosed clipboard clear exception", throwable)
            false
        }
    }

    /**
     * App 自己清剪贴板是最后一条路（广播那条不通时）。
     *
     * 后台读剪贴板会被系统拒掉，[AppClipboard.read] 这时返回 null——读不到就没有比对依据，
     * 只能按老行为清掉；能读到内容而内容已经换了，就不清。
     */
    private fun clearByApp(context: Context, expectedText: String) {
        val current = runCatching { AppClipboard.read(context) }.getOrNull()
        if (current != null && expectedText.isNotBlank() && current.trim() != expectedText.trim()) {
            HyperLog.d(TAG, "clipboard changed since jump, skip app-side clear")
            return
        }
        AppClipboard.clear(context)
        HyperLog.d(TAG, "clipboard replaced with empty text by app")
    }
}
