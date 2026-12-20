package io.github.hypercopy.clipboard.handling

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import io.github.hypercopy.clipboard.AppClipboard
import io.github.hypercopy.clipboard.monitor.ClipboardFocusRequester
import io.github.hypercopy.data.settings.SettingsRepository

class ClipboardFloatingActivity : Activity() {
    private var handled = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!consumeStartToken()) {
            finish()
            return
        }
        if (!SettingsRepository(applicationContext).isShizukuMode()) {
            finish()
            return
        }
        window.setBackgroundDrawableResource(android.R.color.transparent)
        val params = window.attributes
        params.dimAmount = 0f
        params.flags = params.flags or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        window.attributes = params
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        dispatchAction()
    }

    /**
     * `singleTask` 的复用路径：第一次的透明 Activity 还没销毁时又来了一次复制，
     * 系统不再走 onCreate，而是把第二次的 Intent 送到这里。
     *
     * 以前没重写这个方法：新 Intent 没人接，[consumeStartToken] 不会跑，第二次复制的
     * token 一直挂着不被消费——文本静默丢掉，日志里连一行都不留；而这个已经 `handled`
     * 的实例就算再拿到焦点也会被自己的防重入挡回去。现在换了 Intent 就把状态重置，
     * 已经在前台的话立刻处理，没焦点就等 onWindowFocusChanged。
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // 不 setIntent 的话，下面读 intent 里的 action/token 拿到的还是第一次那份
        setIntent(intent)
        handled = false
        if (!consumeStartToken()) {
            finish()
            return
        }
        if (!SettingsRepository(applicationContext).isShizukuMode()) {
            finish()
            return
        }
        if (hasWindowFocus()) dispatchAction()
    }

    private fun dispatchAction() {
        when (intent.getStringExtra(ClipboardFocusRequester.EXTRA_ACTION)) {
            ClipboardFocusRequester.ACTION_CLEAR_CLIPBOARD -> clearClipboardAndFinish()
            else -> readClipboardAndFinish()
        }
    }

    private fun consumeStartToken(): Boolean {
        val token = intent.getStringExtra(ClipboardFocusRequester.EXTRA_START_TOKEN)
        return when (intent.getStringExtra(ClipboardFocusRequester.EXTRA_ACTION)) {
            ClipboardFocusRequester.ACTION_CLEAR_CLIPBOARD -> ClipboardFocusRequester.isPendingClearToken(token)
            else -> ClipboardFocusRequester.consumeToken(token)
        }
    }

    private fun readClipboardAndFinish() {
        if (handled) return
        handled = true
        val source = intent.getStringExtra(ClipboardFocusRequester.EXTRA_SOURCE_PACKAGE).orEmpty()
        // 把这次拿到的前台包回填给请求方：连着复制时下一次就不用再跑 dumpsys 取一遍
        ClipboardFocusRequester.rememberForegroundPackage(source)
        val text = readPrimaryText()
        finishWithoutAnimation()
        if (!text.isNullOrBlank()) {
            // Shizuku 方案里文本是自己在 App 内读到的，同样记一笔，
            // 这样诊断页那张卡在两种监听方式下含义一致：时间变了 = 文本已经交给处理侧
            ClipboardEventProbe.record(applicationContext, PROBE_SOURCE_SHIZUKU, text.length)
            // 规则匹配不能落在主线程：读规则文件、解 JSON、编译上百条正则、再跑两次
            // PackageManager IPC，冷启动时是几十到几百毫秒。广播那条路早就挪到工作线程了，
            // 这里以前是 postDelayed 到主 Looper——窗口明明已经退场，岛还得等这几百毫秒。
            // 延迟本身留着（先让窗口退场，别和岛抢焦点），但排队排到工作线程上：
            // 和广播共用同一条线程，两条路不会并发跑进 ClipboardTextHandler。
            ClipboardTextReceiver.postDelayed(HANDLE_AFTER_FINISH_DELAY_MILLIS) {
                ClipboardTextHandler.handle(applicationContext, text, source)
            }
        }
    }

    private fun clearClipboardAndFinish() {
        if (handled) return
        handled = true
        // 只有剪贴板还是「触发跳转的那段」才清：中间来了一条验证码，那份不该被我们抹掉。
        // 这个 Activity 此刻在前台，读剪贴板是允许的。
        val expected = ClipboardFocusRequester.pendingClearExpectedText()
        val current = runCatching { readPrimaryText() }.getOrNull()
        val changed = expected.isNotBlank() && current != null && current.trim() != expected.trim()
        val cleared = if (changed) {
            false
        } else {
            runCatching { AppClipboard.clear(this) }.isSuccess
        }
        ClipboardFocusRequester.consumeClearToken(
            intent.getStringExtra(ClipboardFocusRequester.EXTRA_START_TOKEN),
            // 内容已经换了也算「处理完了」：调用方据此直接去跳转，不要再退回去无条件清一遍
            cleared || changed,
        )
        finishWithoutAnimation()
    }

    private fun finishWithoutAnimation() {
        overridePendingTransition(0, 0)
        moveTaskToBack(true)
        finishAndRemoveTask()
        overridePendingTransition(0, 0)
    }

    private fun readPrimaryText(): String? = AppClipboard.read(this)

    private companion object {
        const val HANDLE_AFTER_FINISH_DELAY_MILLIS = 120L

        /** 探针里标识「这条是 Shizuku 方案自己读到的」，区别于广播送来的包名。 */
        const val PROBE_SOURCE_SHIZUKU = "shizuku"
    }
}
