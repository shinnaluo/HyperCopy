package io.github.hypercopy.clipboard.handling

import io.github.hypercopy.HyperLog.TAG
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.SystemClock
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.clipboard.jump.PendingJump
import io.github.hypercopy.data.rules.extractFirstInputUrl
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.withinWindow

object SystemLinkHandler {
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

    /**
     * 规则和系统链接谁先走。
     *
     * 老版本是系统链接无条件优先，于是「官方 App 能接走的链接」全被系统接走：规则不参与、
     * 命中次数不计、规则里配的清空剪贴板也不生效。可反过来让规则无条件优先会踩另一个坑——
     * 规则包里普遍有一条 `https?://` 的浏览器兜底，淘宝 / 夸克 / 115 这类链接会全被浏览器抢走。
     *
     * 所以按落点分：规则已经指向一个具体 App（不是通用浏览器）就听规则的；规则命中却只落到
     * 浏览器，而这条链接有专属 App 能处理，才交回系统链接。
     */
    fun prefersSystemLink(context: Context, input: String, rulePackageName: String): Boolean {
        if (rulePackageName.isBlank()) return true
        if (rulePackageName !in genericWebPackages(context.packageManager)) return false
        return createJump(context, input) != null
    }

    /**
     * 这个包是不是「通用浏览器」——也就是能打开任意网址的那几个。
     *
     * 规则库里普遍有一条 `https?://` 的浏览器兜底，它和具体规则会同时命中同一条链接。
     * 兜底只该在没人接的时候上场：淘宝短链就该只给淘宝，不该在岛上再摆一个 Edge 让人选。
     * 判定用的是同一份「能处理 example.com 的包」，和 [prefersSystemLink] 完全同源。
     */
    fun isGenericWebPackage(context: Context, packageName: String): Boolean {
        if (packageName.isBlank()) return false
        return packageName in genericWebPackages(context.packageManager)
    }

    private fun systemViewIntent(uri: Uri): Intent {
        return Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    private fun genericWebPackages(packageManager: PackageManager): Set<String> {
        // 用单调时钟 + 项目统一的 withinWindow：墙钟被回拨时 now - stampedAt 会变成负数，
        // «负数 < TTL» 恒成立，这份「哪些是通用浏览器」的结论就被钉死在旧值上——
        // 用户新装了浏览器、换了默认浏览器，复制链接还是往老地方送。
        val now = SystemClock.elapsedRealtime()
        genericPackagesCache?.let { cached ->
            if (withinWindow(now, genericPackagesCachedAt, GENERIC_CACHE_TTL_MILLIS)) return cached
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
        val now = SystemClock.elapsedRealtime()
        synchronized(urlHandlers) {
            urlHandlers[url]?.let { (stampedAt, packages) ->
                if (withinWindow(now, stampedAt, URL_CACHE_TTL_MILLIS)) return packages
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
