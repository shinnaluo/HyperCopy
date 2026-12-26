package io.github.hypercopy.clipboard.jump

import io.github.hypercopy.HyperLog.TAG
import android.annotation.SuppressLint
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import io.github.hypercopy.HyperLog
import io.github.hypercopy.clipboard.privileged.ActivityLaunchStrategy
import io.github.hypercopy.clipboard.privileged.toViewIntent
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.isWebUrl
import java.util.concurrent.atomic.AtomicBoolean

object HeadlessWebViewResolver {
    private const val TIMEOUT_MILLIS = 3_000L
    private val handler = Handler(Looper.getMainLooper())

    /**
     * 复用一个 WebView 实例。
     * 短链解析本身是低频事件，但每次 new WebView 都要重新初始化内核：
     * 上百毫秒的阻塞加上几 MB~几十 MB 的内存抖动，复用后第二次起几乎零成本。
     * 同一时刻只允许一个解析占用，撞车时直接按原链接跳转，宁可少解析一次也不排队。
     */
    private var reusableWebView: WebView? = null
    private var webViewBusy = false

    /**
     * 池子空闲多久就拆掉实例。
     *
     * 复用省的是「下一次」那几百毫秒，代价是一直留着一个 Chromium 渲染进程（100–200MB 常驻）。
     * 短链解析本来就是低频事件，隔几分钟没人用就该收掉：内存压下来，系统不必为了腾地方去杀别的进程，
     * 间接也省电。下次要用再重新初始化一次，用户感觉不到。
     */
    private const val IDLE_DESTROY_MILLIS = 3 * 60_000L
    private val idleDestroy = Runnable { destroyIdleWebView() }

    /** 用完的实例放回池子，并起一个空闲计时；期间又有解析进来就撤掉计时。 */
    private fun scheduleIdleDestroy() {
        handler.removeCallbacks(idleDestroy)
        handler.postDelayed(idleDestroy, IDLE_DESTROY_MILLIS)
    }

    private fun destroyIdleWebView() {
        if (webViewBusy) return
        val view = reusableWebView ?: return
        reusableWebView = null
        runCatching {
            view.loadUrl("about:blank")
            view.destroy()
        }
        HyperLog.d(TAG, "headless webview destroyed after idle")
    }

    fun resolveAndLaunch(
        context: Context,
        url: String,
        packageName: String,
        clearClipboardAfterJump: Boolean = false,
        userId: Int? = null,
        onLaunched: (Boolean) -> Unit = {},
        expectedText: String = "",
        smallWindow: Boolean = false,
    ) {
        handler.post {
            Resolver(
                context.applicationContext,
                url,
                packageName,
                clearClipboardAfterJump,
                expectedText,
                userId,
                launchWhenResolved = true,
                onLaunched = onLaunched,
                smallWindow = smallWindow,
            ).start()
        }
    }

    fun preload(
        context: Context,
        url: String,
        packageName: String,
        clearClipboardAfterJump: Boolean = false,
        expectedText: String = "",
        smallWindow: Boolean = false,
    ): Preload {
        val preload = Preload(context.applicationContext, url, packageName, clearClipboardAfterJump, expectedText, smallWindow = smallWindow)
        handler.post { preload.start() }
        return preload
    }

    class Preload internal constructor(
        private val context: Context,
        private val url: String,
        private val packageName: String,
        private val clearClipboardAfterJump: Boolean,
        /** 这次触发跳转的剪贴板原文，清空时拿它比对，别误清用户后来的复制。 */
        private val expectedText: String,
        /** 规则里配的「用小窗打开」；启动时原样交给 [ActivityLaunchStrategy]。 */
        private val smallWindow: Boolean = false,
        private var userId: Int? = null,
    ) {
        private val confirmed = AtomicBoolean(false)
        private var resolver: Resolver? = null
        /** 只启动一次：解析回调与 continueLaunch 可能都走到这里。 */
        private val launching = AtomicBoolean(false)
        private var resolvedIntent: android.content.Intent? = null

        /** 真正启动成没成，要给记录页一个准确结果，不能提前按「成功」记。 */
        private var onLaunched: ((Boolean) -> Unit)? = null

        internal fun start() {
            resolver = Resolver(
                context,
                url,
                packageName,
                clearClipboardAfterJump,
                expectedText,
                userId,
                launchWhenResolved = false,
                smallWindow = smallWindow,
                onResolved = { intent ->
                    resolvedIntent = intent
                    if (confirmed.get()) launchResolved(intent)
                },
            ).also { it.start() }
        }

        /**
         * 用户点了确认：解析完了就立刻跳，没解析完就等回调里那句 [launchResolved]。
         * 两种都只在真正启动后回调 [onLaunched]，记录页才不会把失败也记成「跳转成功」。
         */
        fun continueLaunch(userId: Int? = null, onLaunched: (Boolean) -> Unit = {}) {
            this.userId = userId
            this.onLaunched = onLaunched
            confirmed.set(true)
            handler.post {
                resolvedIntent?.let { launchResolved(it) }
            }
        }

        private fun launchResolved(intent: android.content.Intent) {
            val already = !launching.compareAndSet(false, true)
            if (already) return
            val callback = onLaunched
            PendingJumpCoordinator.launchAfterClipboardClear(
                context,
                clearClipboardAfterJump,
                expectedText,
                onLaunched = { launched -> callback?.invoke(launched) },
            ) {
                ActivityLaunchStrategy.launch(context.applicationContext, intent, userId, smallWindow)
            }
        }

        fun cancel() {
            handler.post {
                resolver?.cancel()
                resolver = null
            }
        }
    }

    private class Resolver(
        private val context: Context,
        private val url: String,
        private val packageName: String,
        private val clearClipboardAfterJump: Boolean,
        private val expectedText: String,
        private val userId: Int?,
        private val launchWhenResolved: Boolean,
        private val onResolved: ((android.content.Intent) -> Unit)? = null,
        private val onLaunched: (Boolean) -> Unit = {},
        private val smallWindow: Boolean = false,
    ) {
        private var finished = false
        private var webView: WebView? = null
        private val timeoutRunnable = Runnable { fallback() }

        @SuppressLint("SetJavaScriptEnabled")
        fun start() {
            val view = acquire(context)
            if (view == null) {
                HyperLog.d(TAG, "headless webview busy, fallback to direct launch: $url")
                fallback()
                return
            }
            view.settings.javaScriptEnabled = true
            view.settings.domStorageEnabled = true
            view.settings.useWideViewPort = true
            view.settings.loadWithOverviewMode = true
            view.webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    return handleUrl(request.url.toString())
                }

                override fun onPageFinished(view: WebView, url: String) {
                    view.evaluateJavascript(AUTO_CLICK_ONCE_JS, null)
                }
            }
            webView = view
            handler.postDelayed(timeoutRunnable, TIMEOUT_MILLIS)
            HyperLog.d(TAG, "headless webview load: $url")
            view.loadUrl(url)
        }

        private fun acquire(context: Context): WebView? {
            if (webViewBusy) return null
            // 这一趟要用池子：先把空闲回收的计时撤掉，免得解析到一半实例被拆
            handler.removeCallbacks(idleDestroy)
            val view = reusableWebView ?: runCatching { WebView(context) }.getOrNull() ?: return null
            reusableWebView = view
            webViewBusy = true
            return view
        }

        /** 解析结束不立刻销毁，清空当前页面后放回池子；空闲太久由 [scheduleIdleDestroy] 收掉。 */
        private fun release(view: WebView) {
            runCatching {
                view.webViewClient = WebViewClient()
                view.stopLoading()
                view.loadUrl("about:blank")
            }
            webViewBusy = false
            scheduleIdleDestroy()
        }

        private fun handleUrl(nextUrl: String): Boolean {
            if (isWebUrl(nextUrl)) return false
            finishWithLaunch(nextUrl, "")
            return true
        }

        private fun fallback() {
            if (finished) return
            // 解析没做成（超时，或上一次解析还占着实例）就按原链接打开：这条路以前完全不留痕，
            // 活动记录里看着像「命中规则、跳转成功」，实际打开的是没解析过的短链。
            runCatching {
                EventLogRepository.record(
                    context,
                    EventKind.Timeout,
                    url.take(64),
                )
            }
            finishWithLaunch(url, packageName)
        }

        private fun finishWithLaunch(targetUrl: String, targetPackageName: String) {
            if (finished) return
            finished = true
            handler.removeCallbacks(timeoutRunnable)
            HyperLog.d(TAG, "headless webview resolved: $targetUrl")
            val intent = targetUrl.toViewIntent(targetPackageName)
            onResolved?.invoke(intent)
            if (launchWhenResolved) {
                PendingJumpCoordinator.launchAfterClipboardClear(
                    context,
                    clearClipboardAfterJump,
                    expectedText,
                    onLaunched = onLaunched,
                ) {
                    ActivityLaunchStrategy.launch(context, intent, userId, smallWindow)
                }
            }
            webView?.let { release(it) }
            webView = null
        }

        fun cancel() {
            if (finished) return
            finished = true
            handler.removeCallbacks(timeoutRunnable)
            webView?.let { release(it) }
            webView = null
        }
    }
}



private const val AUTO_CLICK_ONCE_JS = """
(function() {
  var nodes = Array.prototype.slice.call(document.querySelectorAll('a,button,[role="button"]'));
  for (var i = 0; i < nodes.length; i++) {
    var node = nodes[i];
    var text = (node.innerText || node.textContent || node.getAttribute('aria-label') || '').toLowerCase();
    var rect = node.getBoundingClientRect();
    var style = window.getComputedStyle(node);
    if (rect.width > 0 && rect.height > 0 && style.visibility !== 'hidden' && style.display !== 'none') {
      if (text.indexOf('打开') >= 0 || text.indexOf('app') >= 0 || text.indexOf('open') >= 0) {
        node.click();
        return true;
      }
    }
  }
  for (var j = 0; j < nodes.length; j++) {
    var fallback = nodes[j];
    var fallbackRect = fallback.getBoundingClientRect();
    var fallbackStyle = window.getComputedStyle(fallback);
    if (fallbackRect.width > 0 && fallbackRect.height > 0 && fallbackStyle.visibility !== 'hidden' && fallbackStyle.display !== 'none') {
      fallback.click();
      return true;
    }
  }
  return false;
})();
"""
