package io.github.hypercopy.clipboard.handling

import io.github.hypercopy.HyperLog.TAG
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import io.github.hypercopy.Config
import io.github.hypercopy.ErrorSummary
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.settings.SettingsRepository


/**
 * 入口闸门。
 *
 * 这个 receiver 只能 exported（hook 跑在被 hook 的 App 进程里，不是 system_server，
 * 加签名级权限连模块自己都发不进来，见 AndroidManifest 里那段注释），
 * 也就是说任何 App 都能往这里发广播。权限上堵不住，就在入口做兜底：
 * - 同一来源 1 秒只认一条：挡住「某个 App 循环广播」把 CPU、活动记录一起刷满；
 * - 超过上限的文本直接丢：规则匹配用的是一串正则，超长文本能让一次处理卡住好几秒。上限与
 *   hook、处理侧共用一个常量。
 */
internal object BroadcastGate {
    /**
     * 这里以前写死 8KB，但 hook 与处理侧的上限都是 [Config.CLIPBOARD_TEXT_MAX_LENGTH]（16KB）——
     * 中间这段文本被 hook 送出来了、处理侧也愿意收，却在入口被静默丢掉，只在调试日志里留一行。
     * 上限现在只认一个来源，不再各写一套。
     */
    private const val MAX_TEXT_LENGTH = Config.CLIPBOARD_TEXT_MAX_LENGTH
    private const val MIN_INTERVAL_MILLIS = 1_000L
    private const val MAX_TRACKED_SOURCES = 16
    private val lastAcceptedAt = LinkedHashMap<String, Long>()

    fun shouldAccept(source: String, text: String, now: Long): Boolean {
        if (text.length > MAX_TEXT_LENGTH) {
            HyperLog.d(TAG, "clipboard text dropped, too long len=${text.length} source=$source")
            return false
        }
        val key = source.take(64)
        synchronized(lastAcceptedAt) {
            val last = lastAcceptedAt[key]
            // 差值必须落在 0..MIN_INTERVAL 之间才算「刚来过」。负值说明时间往回跳了：
            // 以前只判 `< MIN_INTERVAL`，一个负数差值会让这个来源一直被限流，
            // 直到墙钟追上来为止——那段时间剪贴板监听整个失效，日志还只说「被限流」
            val delta = if (last == null) Long.MAX_VALUE else now - last
            if (delta in 0 until MIN_INTERVAL_MILLIS) {
                HyperLog.d(TAG, "clipboard broadcast throttled source=$key")
                return false
            }
            lastAcceptedAt.remove(key)
            lastAcceptedAt[key] = now
            while (lastAcceptedAt.size > MAX_TRACKED_SOURCES) {
                lastAcceptedAt.remove(lastAcceptedAt.keys.first())
            }
        }
        return true
    }
}

class ClipboardTextReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Config.ACTION_HANDLE_CLIPBOARD_TEXT) return
        val text = intent.getStringExtra(Config.EXTRA_CLIPBOARD_TEXT) ?: return
        val source = intent.getStringExtra(Config.EXTRA_CLIPBOARD_SOURCE) ?: "unknown"
        // 限流算的是「离上一条过了多久」，得用单调时钟：墙钟被用户往回一调，
        // 差值变负，这个来源就会一直被限流（ClipboardTextHandler 的去重早就是这么做的）
        if (!BroadcastGate.shouldAccept(source, text, SystemClock.elapsedRealtime())) return
        // 广播是系统进程发来的前台广播，onReceive 有超时；读盘、判监听模式、跑规则、发通知全部挪到工作线程，
        // 主线程只做取 extra 这类纯内存操作，冷启动时不占主线程时间。
        val appContext = context.applicationContext
        val pendingResult = goAsync()
        worker.execute {
            try {
                // 先记「收到了什么」：这段文本能不能走到规则判定是下一步的事，
                // 但只要这里没打上时间，就说明 hook 压根没把文本送过来。
                // 这一步放在工作线程里：它要打开一个 SharedPreferences 文件，
                // 冷启动的第一次会在广播主线程上读盘。
                ClipboardEventProbe.record(appContext, source, text.length)
                val mode = SettingsRepository(appContext).readClipboardMonitorMode()
                if (mode == Config.CLIPBOARD_MONITOR_MODE_LSPOSED) {
                    ClipboardTextHandler.handle(appContext, text, source)
                } else {
                    HyperLog.d(TAG, "clipboard broadcast ignored, monitor mode=$mode")
                }
            } catch (throwable: Throwable) {
                // 用 e 而不是 d：这类失败默认级别（基础）就该留下，不该只有开了调试才看得见
                HyperLog.e(TAG, "handle clipboard text failed", throwable)
                // 异常也得留一条：只写日志等于什么都不留，用户看到的就是「没反应」。
                // detail 里带 cause 链和头几帧，`NoClassDefFoundError: zp1` 这种光有类名的
                // 异常才会露出真正的根因，不用再让用户复现第二次。
                val reason = ErrorSummary.brief(throwable)
                runCatching {
                    EventLogRepository.record(appContext, EventKind.Failed, reason)
                }
            } finally {
                runCatching { pendingResult.finish() }
            }
        }
    }

    internal companion object {
        /**
         * 处理剪贴板的单条工作线程，进程内共用。
         *
         * 以前是每条广播都新建一个 Thread：连着复制几条就要创建几个线程，而且两条来自
         * 不同来源的广播（入口限流是按来源算的）会真的并发跑进 [ClipboardTextHandler]，
         * 那个对象里的「上一条文本」「按使用次数排好的规则」都是普通字段，并发下既可能
         * 重复发一条通知，也会让规则重排算两遍。换成单线程执行器：线程只建一次，
         * 处理天然串行。
         *
         * 用 Scheduled 版是为了透明 Activity 那条路：它要「先让窗口退场、120ms 后再跑规则」，
         * 这点延迟以前是 `postDelayed` 到主 Looper 上，等于把整段规则匹配压在主线程；
         * 现在同样能延后，但和广播那条路共用这一条工作线程。
         */
        /**
         * 延后 [delayMillis] 再在剪贴板工作线程上跑 [block]。
         *
         * 给透明 Activity 那条路用：它要先把窗口退场、稍等一下再处理，但处理本身
         * （读规则、解 JSON、编译正则、查 PackageManager）不能压在主线程上。
         */
        fun postDelayed(delayMillis: Long, block: () -> Unit) {
            worker.schedule(block, delayMillis, java.util.concurrent.TimeUnit.MILLISECONDS)
        }

        val worker: java.util.concurrent.ScheduledExecutorService =
            java.util.concurrent.Executors.newSingleThreadScheduledExecutor { runnable ->
                Thread(runnable, "HyperCopy-ClipboardReceiver").apply { isDaemon = true }
            }
    }
}