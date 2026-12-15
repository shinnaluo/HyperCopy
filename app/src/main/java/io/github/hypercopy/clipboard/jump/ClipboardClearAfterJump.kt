package io.github.hypercopy.clipboard.jump

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.clipboard.monitor.ClipboardFocusRequester
import io.github.hypercopy.data.settings.SettingsRepository
import java.util.concurrent.CountDownLatch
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
 * 这个顺序以前是散在三个函数里的：`clearClipboardIfNeeded` 只走「LSPosed → App」，
 * `launchAfterClipboardClear` 走「LSPosed → Shizuku → App」，差异埋在控制流里，看代码不直观。
 * 收成一张表之后，差异只剩一个 [launching] 参数：Shizuku 那条路要靠「拉起目标应用」才成立，
 * 单纯清空时没有前台可借，自然不走。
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
 * 跳转后清空剪贴板的三条路，以及它们各自的超时兜底。
 *
 * 从 `PendingJumpCoordinator` 搬出来：那边同时管着入口、通知、候选页、记录，
 * 这里只关心「把这段文字从剪贴板拿掉，且别误伤用户后来复制的东西」。
 */
internal object ClipboardClearAfterJump {
    private const val TAG = "HyperCopy"

    /** 有序广播的回执一般不慢；超时就当没清成，退到 App 侧。 */
    private const val LSPOSED_TIMEOUT_MILLIS = 500L

    /** 等 Shizuku 把目标应用拉到前台的时间。 */
    private const val SHIZUKU_TIMEOUT_MILLIS = 1_200L

    /** 广播回执要在没有 Looper 的线程上收，主线程等着会卡住界面。 */
    private val clearHandler by lazy {
        Handler(HandlerThread("hypercopy-clipboard-clear").apply { start() }.looper)
    }

    private fun mode(context: Context): Pair<Boolean, Boolean> {
        val repository = SettingsRepository(context.applicationContext)
        val lsposed = repository.readClipboardMonitorMode() == Config.CLIPBOARD_MONITOR_MODE_LSPOSED
        return lsposed to repository.isShizukuMode()
    }

    /** 只清，不跳：没有前台可借，不走 Shizuku 那条。 */
    fun clearIfNeeded(context: Context, expectedText: String) {
        val (lsposedMode, shizukuMode) = mode(context)
        for (path in planClipboardClear(lsposedMode, shizukuMode, launching = false)) {
            when (path) {
                ClipboardClearPath.Lsposed -> if (clearByLsposed(context, expectedText)) return
                ClipboardClearPath.ShizukuForeground -> Unit // 不跳就没有这一步，见 planClipboardClear
                ClipboardClearPath.AppFallback -> {
                    clearByApp(context, expectedText)
                    return
                }
            }
        }
    }

    /** 清完（或清失败退到 App 侧）再跳；跳转本身不能被清理卡住。 */
    fun launchAfterClear(context: Context, expectedText: String, launch: () -> Unit) {
        val (lsposedMode, shizukuMode) = mode(context)
        for (path in planClipboardClear(lsposedMode, shizukuMode, launching = true)) {
            when (path) {
                ClipboardClearPath.Lsposed -> if (clearByLsposed(context, expectedText)) {
                    launch()
                    return
                }
                ClipboardClearPath.ShizukuForeground -> if (launchAfterShizukuForegroundClear(context, expectedText, launch)) {
                    return
                }
                ClipboardClearPath.AppFallback -> {
                    clearByApp(context, expectedText)
                    launch()
                    return
                }
            }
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
                clearHandler,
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
        var completed = false
        val token = ClipboardFocusRequester.requestClear(context.applicationContext, expectedText) { success ->
            if (completed) return@requestClear
            completed = true
            if (success) {
                HyperLog.d(TAG, "clipboard replaced with empty text by Shizuku foreground")
            } else {
                clearByApp(context, expectedText)
            }
            launch()
        } ?: return false
        Handler(context.mainLooper).postDelayed({
            if (completed) return@postDelayed
            completed = true
            ClipboardFocusRequester.cancelClearToken(token)
            HyperLog.d(TAG, "Shizuku foreground clipboard clear timed out")
            clearByApp(context, expectedText)
            launch()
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