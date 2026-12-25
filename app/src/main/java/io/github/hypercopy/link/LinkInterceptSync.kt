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
            // 排除项跟名单一起走同一条广播：hook 侧两件事必须同一个版本，分两次推会出现
            // 「名单已生效、排除还没到」的窗口，那一下正好把该放行的链接接管走
            val exclusions = ArrayList(LinkInterceptExclusions.flatten(repository.readLinkInterceptExclusions()))
            val intent = Intent(Config.ACTION_SYNC_LINK_INTERCEPT)
                .putExtra(Config.EXTRA_LINK_INTERCEPT_ENABLED, enabled)
                .putStringArrayListExtra(Config.EXTRA_LINK_INTERCEPT_PACKAGES, packages)
                .putStringArrayListExtra(Config.EXTRA_LINK_INTERCEPT_EXCLUSIONS, exclusions)
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            appContext.sendBroadcast(intent, Config.PERMISSION_SYNC_TRIGGERS)
            HyperLog.d(
                HyperLog.TAG,
                "sync link intercept: enabled=$enabled, packages=${packages.size}, exclusions=${exclusions.size}",
            )
        }.onFailure { throwable ->
            HyperLog.d(HyperLog.TAG, "sync link intercept failed", throwable)
        }
    }
}
