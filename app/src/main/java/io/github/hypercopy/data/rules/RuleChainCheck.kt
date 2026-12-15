package io.github.hypercopy.data.rules

import io.github.hypercopy.ErrorSummary

/**
 * 复制链路自检：真的把每次复制都要走的三步跑一遍。
 *
 * 排序（[orderRulesByUsage]）→ 洗跟踪参数（[stripTrackingParams]）→ 编译触发正则（[cachedRegex]）。
 * 以前这三步只在真复制时才执行，挂了也只会在活动记录里留一句
 * `NoClassDefFoundError: <类名>`：既分不清是类初始化炸了，还是某条正则编译不过，
 * 也没法在手机上主动验一次。诊断页点「刷新」就能在这里看到结论和完整异常链。
 */
object RuleChainCheck {
    data class Outcome(val ok: Boolean, val detail: String = "")

    fun run(): Outcome = runCatching {
        orderRulesByUsage(emptyList(), emptyMap())
        stripTrackingParams("https://example.com/a?utm_source=x&id=2")
        resolveRuleCandidates("", emptyList(), null, 1)
        cachedRegex(".*tb\\.cn/.*")
        cachedRegex("\\$\\{(\\d+)\\}|\\$(\\d+)")
    }.fold(
        onSuccess = { Outcome(ok = true) },
        onFailure = { Outcome(ok = false, detail = ErrorSummary.brief(it)) },
    )
}