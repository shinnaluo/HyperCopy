package io.github.hypercopy.data

import android.content.Context

/**
 * 目标 App 的显示名：装了就用系统标签，查不到退回包名。
 *
 * 这套写法原先在事件记录、跳转协调、系统链接三处各抄了一份，改兜底逻辑要改三遍；
 * 现在只留这一份，行为保持「读不到就用包名」，不抛异常。
 */
internal fun Context.packageLabel(packageName: String): String {
    if (packageName.isBlank()) return ""
    return runCatching {
        val info = packageManager.getApplicationInfo(packageName, 0)
        packageManager.getApplicationLabel(info).toString()
    }.getOrDefault(packageName)
}