package io.github.hypercopy.clipboard.handling

import io.github.hypercopy.Config

/**
 * App 名单要不要挡掉这次复制。
 *
 * 两种模式对「来源不明」的态度必须不一样，这里以前是同一个 `source.isBlank() -> false`：
 *
 * - 黑名单是「这些应用别管」：来源不明时谈不上命中名单，照常处理；
 * - 白名单是「只在这些应用里管」：来源不明就等于证明不了它属于白名单，应当按「不管」处理。
 *
 * 两条监听链路对「不明」的表达还不一样：hook 送过来的是字面量 `unknown`（非空，白名单会挡住），
 * Shizuku 的前台包取不到时是空串（以前被放过去了）。同一个「取不到来源」，换个监听方式结论相反，
 * 白名单在 Shizuku 下等于没设。现在统一按「来源不明就不处理」。
 */
internal fun shouldSkipByAppList(source: String, workMode: String, packages: Set<String>): Boolean =
    when (workMode) {
        Config.APP_LIST_WORK_MODE_BLACKLIST -> source.isNotBlank() && source in packages
        Config.APP_LIST_WORK_MODE_WHITELIST -> source.isBlank() || source !in packages
        else -> false
    }
