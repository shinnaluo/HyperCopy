package io.github.hypercopy.data

import android.content.Context
import java.util.concurrent.ConcurrentHashMap

/**
 * 应用名的进程内缓存。
 *
 * 规则页每帧都在组合里给几十上百条规则取应用名，每次都走一遍 PackageManager 是白花时间；
 * 没装的包还会反复抛 NameNotFoundException（异常构造本身就不便宜）。
 * 装上/卸掉的目标几分钟内自己会刷新：命中的标签长缓存，没装的结果 5 分钟后重查。
 */
private object PackageLabelCache {
    private class Entry(val label: String?, val at: Long)

    private val entries = ConcurrentHashMap<String, Entry>()
    private const val NEGATIVE_TTL_MS = 5 * 60 * 1000L

    fun lookup(context: Context, packageName: String): String? {
        val cached = entries[packageName]
        if (cached != null) {
            val stillFresh = cached.label != null ||
                System.currentTimeMillis() - cached.at <= NEGATIVE_TTL_MS
            if (stillFresh) return cached.label
        }
        val resolved = runCatching {
            val info = context.packageManager.getApplicationInfo(packageName, 0)
            context.packageManager.getApplicationLabel(info).toString().takeIf { it.isNotBlank() }
        }.getOrNull()
        entries[packageName] = Entry(resolved, System.currentTimeMillis())
        return resolved
    }

    fun clear() = entries.clear()
}

/** 查得到就返回系统标签，没装返回 null —— 调用方自己决定退回什么。 */
internal fun Context.packageLabelOrNull(packageName: String): String? {
    if (packageName.isBlank()) return null
    return PackageLabelCache.lookup(this, packageName)
}

/** 目标 App 的显示名：装了就用系统标签，查不到退回包名。 */
internal fun Context.packageLabel(packageName: String): String =
    packageLabelOrNull(packageName) ?: packageName

/** 装/卸应用后清一次，免得旧名字挂到新一轮规则上。 */
internal fun clearPackageLabelCache() = PackageLabelCache.clear()