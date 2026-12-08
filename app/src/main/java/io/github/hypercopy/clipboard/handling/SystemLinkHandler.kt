package io.github.hypercopy.clipboard.handling

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.jump.PendingJump
import io.github.hypercopy.data.rules.extractFirstInputUrl
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.data.systemlink.SystemLinkRepository

object SystemLinkHandler {
    private const val TAG = "HyperCopy"
    private const val GENERIC_WEB_URL = "https://www.example.com/"

    /** 通用浏览器集合基本不变，却每次复制都要问一遍 PackageManager，缓存一分钟。 */
    private const val GENERIC_CACHE_TTL_MILLIS = 60_000L
    @Volatile
    private var genericPackagesCache: Set<String>? = null
    @Volatile
    private var genericPackagesCachedAt = 0L

    /** 同一个链接经常被反复复制，URL → 能处理它的包，命中就不用再问系统。 */
    private const val URL_CACHE_SIZE = 16
    private val urlHandlers = object : LinkedHashMap<String, Pair<Long, List<String>>>(8, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, List<String>>>): Boolean =
            size > URL_CACHE_SIZE
    }
    private const val URL_CACHE_TTL_MILLIS = 60_000L

    fun createJump(context: Context, input: String): PendingJump.SystemLinkJump? {
        val url = extractFirstInputUrl(input) ?: return null
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        if (!uri.scheme.equals("http", true) && !uri.scheme.equals("https", true)) return null

        val packageManager = context.packageManager
        // queryIntentActivities 已经是按优先级排好的，第一个非浏览器包就是系统会默认打开的那个，
        // 不再额外调一次 resolveActivity（少一次跨进程 IPC）
        val handlers = queryHandlerPackages(packageManager, url)
        val appSpecificPackages = handlers.toSet() - genericWebPackages(packageManager) - context.packageName
        if (appSpecificPackages.isEmpty()) {
            HyperLog.d(TAG, "system link skipped, no app-specific handler: $url")
            return null
        }

        val packageName = handlers.firstOrNull { it in appSpecificPackages } ?: appSpecificPackages.first()
        val userId = SettingsRepository(context.applicationContext).readSystemLinkUserId()
        return PendingJump.SystemLinkJump(
            title = context.getString(R.string.rule_system_link_title),
            url = url,
            userId = userId,
            packageName = packageName,
        )
    }

    private fun systemViewIntent(uri: Uri): Intent {
        return Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun genericWebPackages(packageManager: PackageManager): Set<String> {
        val now = System.currentTimeMillis()
        genericPackagesCache?.let { cached ->
            if (now - genericPackagesCachedAt < GENERIC_CACHE_TTL_MILLIS) return cached
        }
        val computed = queryPackages(packageManager, systemViewIntent(Uri.parse(GENERIC_WEB_URL)))
        genericPackagesCache = computed
        genericPackagesCachedAt = now
        return computed
    }

    /**
     * 能处理这个 URL 的包（保持系统给的优先级顺序）。
     * 同一个链接短时间内被复制多次时直接命中缓存，不再跨进程查询。
     */
    private fun queryHandlerPackages(packageManager: PackageManager, url: String): List<String> {
        val now = System.currentTimeMillis()
        synchronized(urlHandlers) {
            urlHandlers[url]?.let { (stampedAt, packages) ->
                if (now - stampedAt < URL_CACHE_TTL_MILLIS) return packages
            }
        }
        val packages = queryPackages(packageManager, systemViewIntent(Uri.parse(url))).toList()
        synchronized(urlHandlers) { urlHandlers[url] = now to packages }
        return packages
    }

    private fun queryPackages(packageManager: PackageManager, intent: Intent): Set<String> {
        return if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        }.mapNotNull { it.activityInfo?.packageName }.toSet()
    }
}
