package io.github.hypercopy.link

import android.content.Context

/**
 * hook 侧「配置收到没有」的回执。
 *
 * 「点链接拦截」的开关、名单、排除项都在 App 进程里，判定却跑在 `system_server`：App 只能推广播，
 * 推没推到、hook 收没收到，界面上原本看不出来。于是出现两种长得完全一样的情况——
 * 一种是配置确实生效了、只是还没点过链接，另一种是模块没勾选 / 改完没重启 / 广播被延后，
 * hook 里那几个字段还是空的。用户只能靠"点一次看看管不管用"反推。
 *
 * 所以 hook 每次应用完一份配置就回一条 `ACTION_LINK_INTERCEPT_ACK`，这里把最近一次回执记下来。
 * 记的是「hook 手上那份配置长什么样」，诊断页拿它和 App 当前设置比：
 * 没回执 = 没收到；数字对不上 = 收到的是旧的一份。三种状态都不是猜的。
 *
 * 存在独立 prefs 里，跟设置分区：这是本机运行状态，进整包备份搬去另一台手机只会误导诊断。
 */
object LinkInterceptAck {

    private const val PREFS = "hypercopy_link_ack"
    private const val KEY_AT = "at"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_PACKAGES = "packages"
    private const val KEY_EXCLUSIONS = "exclusions"

    /** hook 手上那一份配置：开关、拦截名单条数、排除项条数。 */
    data class Snapshot(val at: Long, val enabled: Boolean, val packages: Int, val exclusions: Int)

    fun record(context: Context, enabled: Boolean, packages: Int, exclusions: Int) {
        runCatching {
            prefs(context).edit()
                .putLong(KEY_AT, System.currentTimeMillis())
                .putBoolean(KEY_ENABLED, enabled)
                .putInt(KEY_PACKAGES, packages)
                .putInt(KEY_EXCLUSIONS, exclusions)
                .apply()
        }
    }

    /** 最近一次回执；从没收到过返回 null（那本身就是结论）。 */
    fun read(context: Context): Snapshot? = runCatching {
        val prefs = prefs(context)
        val at = prefs.getLong(KEY_AT, 0L)
        if (at <= 0L) {
            null
        } else {
            Snapshot(
                at = at,
                enabled = prefs.getBoolean(KEY_ENABLED, false),
                packages = prefs.getInt(KEY_PACKAGES, 0),
                exclusions = prefs.getInt(KEY_EXCLUSIONS, 0),
            )
        }
    }.getOrNull()

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
