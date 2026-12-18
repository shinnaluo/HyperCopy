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
import io.github.hypercopy.clipboard.monitor.ClipboardFocusRequester
import io.github.hypercopy.data.settings.SettingsRepository
import java.util.concurrent.CountDownLatch
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.TimeUnit

/** 跳完清剪贴板时，先试哪条路。 */
internal enum class ClipboardClearPath {
    /** 发给 system_server 的有序广播，由 LSPosed 模块在那边比对并清空。 */
    Lsposed,

    /** Shizuku 模式：把目标应用拉到前台的那一下顺手清，不用等广播回执。 */
    ShizukuForeground,

    /** 都不通时 App 自己清，能读到内容就比对一下。 */
    AppFallback,
}

/**
 * 清剪贴板的尝试顺序。
 *
 * 这个顺序以前是散在几个函数里的：清空走「LSPosed → App」、清完再跳走
 * 「LSPosed → Shizuku → App」，差异埋在控制流里，看代码不直观。收成一张表之后，
 * 差异只剩一个 [launching] 参数：Shizuku 那条路要靠「拉起目标应用」才成立。
 */
internal fun planClipboardClear(
    lsposedMode: Boolean,
    shizukuMode: Boolean,
    launching: Boolean,
): List<ClipboardClearPath> = buildList {
    if (lsposedMode) add(ClipboardClearPath.Lsposed)
    if (launching && shizukuMode) add(ClipboardClearPath.ShizukuForeground)
    add(ClipboardClearPath.AppFallback)
}

/**
 * 跳转失败时要不要把清掉的链接放回去。
 *
 * 「跳转后清空剪贴板」的前提是**跳过去了**：链接已经交给目标 App，剪贴板留着它是脏数据。
 * 但清空发生在启动之前（Shizuku 那条路要靠「拉起目标应用」的那一下顺手清），所以启动失败时
 * 剪贴板已经被清成空——用户最需要这条链接的那一刻，它没了，记录里还写着「启动失败」。
 * 这里按结果补一次还原，只在「本来就要求清空」且确实没启动起来时做。
 */
internal fun shouldRestoreClipboardAfterFailure(clearClipboardAfterJump: Boolean, launched: Boolean): Boolean =
    clearClipboardAfterJump && !launched

/**
 * 一次收尾只许发生一回。
 *
 * Shizuku 那条路上「透明 Activity 清了」和「等超时」是两条独立来源，谁先到都可能，
 * 两边谁后到都必须什么都不做——否则一次复制会跳两遍，历史里也记两条。
 */
internal class ClearOnce {
    private val done = AtomicBoolean(false)

    /** 第一次返回 true，之后一律 false；多线程同时抢也只有一条能拿到 true。 */
    fun claim(): Boolean = done.compareAndSet(false, true)
}

/**
 * 跳转后清空剪贴板的三条路，以及它们各自的超时兜底。
 *
 * 从 `PendingJumpCoordinator` 搬出来：那边同时管着入口、通知、候选页、记录，
 * 这里只关心「把这段文字从剪贴板拿掉，且别误伤用户后来复制的东西」。
 */
internal object ClipboardClearAfterJump {

    /** 有序广播的回执一般不慢；超时就当没清成，退到 App 侧。 */
    private const val LSPOSED_TIMEOUT_MILLIS = 500L

    /** 等 Shizuku 把目标应用拉到前台的时间。 */
    private const val SHIZUKU_TIMEOUT_MILLIS = 1_200L

    /** 等待和开跑都在后台：主线程上等回执会把界面卡住。回执本身走主线程（见 clearByLsposed）。 */
    private val clearHandler by lazy {
        Handler(HandlerThread("hypercopy-clipboard-clear").apply { start() }.looper)
    }

    private fun mode(context: Context): Pair<Boolean, Boolean> {
        val repository = SettingsRepository(context.applicationContext)
        val lsposed = repository.readClipboardMonitorMode() == Config.CLIPBOARD_MONITOR_MODE_LSPOSED
        return lsposed to repository.isShizukuMode()
    }

    /**
     * 清完（或清失败退到 App 侧）再跳；跳转本身不能被清理卡住。
     *
     * [onLaunched] 拿到的是这次到底启动成功没有，由 [launch] 的返回值决定。以前这个结果
     * 是调用方从外部变量里读的：Shizuku 那条路要等目标应用被拉到前台才回调，函数早就
     * 返回了，外部变量还是初始的 false——于是明明跳过去了，记录里写的是「启动失败」。
     * 现在结果只能通过这个回调拿到，就没有「太早读」的机会。
     *
     * 主线程上不许等：LSPosed 那条路要等有序广播回执（最多 500ms），Shizuku 那条路
     * 要等目标应用上前台。整段挪到后台线程，界面不跟着卡。
     */
    fun launchAfterClear(
        context: Context,
        expectedText: String,
        launch: () -> Boolean,
        onLaunched: (Boolean) -> Unit = {},
    ) {
        val appContext = context.applicationContext
        val work = Runnable {
            val (lsposedMode, shizukuMode) = mode(appContext)
            for (path in planClipboardClear(lsposedMode, shizukuMode, launching = true)) {
                when (path) {
                    ClipboardClearPath.Lsposed -> if (clearByLsposed(appContext, expectedText)) {
                        onLaunched(launch())
                        return@Runnable
                    }
                    ClipboardClearPath.ShizukuForeground -> if (
                        launchAfterShizukuForegroundClear(appContext, expectedText) { onLaunched(launch()) }
                    ) {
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

    private fun clearByLsposed(context: Context, expectedText: String): Boolean {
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

    /** @return true 表示这条路上已经接管了跳转（无论清成清败），调用方不要重复跳。 */
    private fun launchAfterShizukuForegroundClear(
        context: Context,
        expectedText: String,
        launch: () -> Unit,
    ): Boolean {
        // 回执来自透明 Activity 的 onDestroy 前后，超时来自主线程：两边都可能先到，
        // 用原子量抢一次，避免「回执到了又赶上超时」把这次跳触发两遍
        val done = ClearOnce()
        val finish = { success: Boolean ->
            if (done.claim()) {
                // 收尾不能在主线程做：`clearByApp` 要读剪贴板、`launch()` 要过 binder 起 Activity，
                // 这里等出来的时间会直接压在界面上。这个文件开头就写着「主线程上不许等」，超时那条却漏了
                clearHandler.post {
                    if (success) {
                        HyperLog.d(TAG, "clipboard replaced with empty text by Shizuku foreground")
                    } else {
                        clearByApp(context, expectedText)
                    }
                    launch()
                }
            }
        }
        val token = ClipboardFocusRequester.requestClear(context.applicationContext, expectedText) { success ->
            finish(success)
        } ?: return false
        Handler(context.mainLooper).postDelayed({
            if (done.claim()) {
                ClipboardFocusRequester.cancelClearToken(token)
                HyperLog.d(TAG, "Shizuku foreground clipboard clear timed out")
                clearHandler.post {
                    clearByApp(context, expectedText)
                    launch()
                }
            }
        }, SHIZUKU_TIMEOUT_MILLIS)
        return true
    }

    /**
     * App 自己清剪贴板是最后一条路（前两条都不通时）。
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