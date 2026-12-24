package io.github.hypercopy.link

import android.content.Context
import android.content.Intent
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.settings.SettingsRepository

/**
 * 把「点链接拦截」的开关与拦截名单推给 system_server 里的 hook。
 *
 * 和触发索引一样，hook 侧的内存是空的（system_server 重启就没了），所以除了改动时立刻同步，
 * App 每次冷启动也要补一次——没收到过配置的 hook 一律不拦，宁可功能暂时不生效，也不能让
 * 一个空名单变成「谁都拦」或者「配置丢了还照旧拦」。
 */
object LinkInterceptSync {

    fun sync(context: Context) {
        val appContext = context.applicationContext
        runCatching {
            val repository = SettingsRepository(appContext)
            val enabled = repository.readLinkInterceptEnabled()
            val packages = ArrayList(repository.readLinkInterceptPackages())
            val intent = Intent(Config.ACTION_SYNC_LINK_INTERCEPT)
                .putExtra(Config.EXTRA_LINK_INTERCEPT_ENABLED, enabled)
                .putStringArrayListExtra(Config.EXTRA_LINK_INTERCEPT_PACKAGES, packages)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            appContext.sendBroadcast(intent, Config.PERMISSION_SYNC_TRIGGERS)
            HyperLog.d(HyperLog.TAG, "sync link intercept: enabled=$enabled, packages=${packages.size}")
        }.onFailure { throwable ->
            HyperLog.d(HyperLog.TAG, "sync link intercept failed", throwable)
        }
    }
}
