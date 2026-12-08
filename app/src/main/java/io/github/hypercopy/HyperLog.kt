package io.github.hypercopy

import android.content.Context
import android.util.Log

/**
 * 日志开关。
 *
 * 级别存在 SharedPreferences 里，以前每次打日志都要取一次 prefs 再 getInt；
 * 复制这条热路径上一次事件会打 2~3 条，等于白读好几次配置。现在级别缓存在内存，
 * 只有设置页真的改了级别才刷新（[invalidateLevel]）。
 */
object HyperLog {
    @Volatile
    private var context: Context? = null

    @Volatile
    private var cachedLevel: Int = Config.DEFAULT_LOG_LEVEL

    fun init(context: Context) {
        this.context = context.applicationContext
        refreshLevel()
    }

    /** 设置里的日志级别变了之后调用一次。 */
    fun invalidateLevel() {
        refreshLevel()
    }

    private fun refreshLevel() {
        val appContext = context ?: return
        cachedLevel = runCatching {
            appContext.getSharedPreferences(Config.PREFS_NAME, Context.MODE_PRIVATE)
                .getInt(Config.KEY_LOG_LEVEL, Config.DEFAULT_LOG_LEVEL)
        }.getOrDefault(Config.DEFAULT_LOG_LEVEL)
    }

    fun d(tag: String, message: String) {
        if (cachedLevel >= Config.LOG_LEVEL_DEBUG) Log.d(tag, message)
    }

    fun d(tag: String, message: String, throwable: Throwable) {
        if (cachedLevel >= Config.LOG_LEVEL_DEBUG) Log.d(tag, message, throwable)
    }

    fun w(tag: String, message: String) {
        if (cachedLevel >= Config.LOG_LEVEL_BASIC) Log.w(tag, message)
    }

    fun w(tag: String, message: String, throwable: Throwable) {
        if (cachedLevel >= Config.LOG_LEVEL_BASIC) Log.w(tag, message, throwable)
    }

    fun e(tag: String, message: String, throwable: Throwable) {
        if (cachedLevel >= Config.LOG_LEVEL_BASIC) Log.e(tag, message, throwable)
    }
}