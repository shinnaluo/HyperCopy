package io.github.hypercopy.data.rules

/**
 * 单条规则在一次诊断里的结论。
 *
 * 运行时 `resolveRule` 命中即返回，没命中的规则一律静默跳过，用户只能看到「没反应」。
 * 这里把每条规则卡在哪一步都记下来，规则页的「规则诊断」直接把这张表画出来。
 */
enum class RuleVerdict {
    Disabled,
    TriggerMiss,
    ExtractMiss,
    TargetMissing,
    Matched,
}

data class RuleDiagnosis(
    val rule: RuleConfig,
    /** 运行时层号（1 起，同层是候选关系）。 */
    val tier: Int,
    val verdict: RuleVerdict,
    /** 命中的那条触发正则原文，没命中时为空。 */
    val hitPattern: String? = null,
    val parameters: Map<String, String> = emptyMap(),
    /** 按模板拼出来的最终地址；直接启动 / 模板为空时为 null。 */
    val resolvedUrl: String? = null,
    val hits: Int = 0,
    /** 有更靠前的规则已经命中，这条虽然在运行时会排在它后面尝试。 */
    val shadowed: Boolean = false,
)

data class DiagnosticsReport(
    val input: String,
    val inputUrl: String?,
    /** 规则库里一条规则都没有。 */
    val empty: Boolean = false,
    val items: List<RuleDiagnosis> = emptyList(),
    val chosen: RuleDiagnosis? = null,
)

private const val DIAGNOSTICS_TEXT_MAX_LENGTH = 16_384

/**
 * 诊断一条剪贴板文本会被哪条规则接走。
 *
 * 判定顺序与运行时完全一致：启用 → 触发正则 → 目标是否安装 → 提取捕获组。
 * 唯一没做的网络/进程动作是「目标 App 是否真的能接收这个 intent」，那部分只能真机验证。
 */
fun diagnoseRules(
    text: String,
    rules: List<RuleConfig>,
    installed: (String) -> Boolean = { true },
    usage: Map<String, Int> = emptyMap(),
    orderByUsage: Boolean = true,
): DiagnosticsReport {
    val input = text.trim().take(DIAGNOSTICS_TEXT_MAX_LENGTH)
    if (input.isEmpty()) return DiagnosticsReport(input = "", inputUrl = null, empty = rules.isEmpty())
    val ordered = if (orderByUsage) orderRulesByUsage(rules, usage) else rules
    val tiers = ordered.effectivePriorities()
    val items = ArrayList<RuleDiagnosis>(ordered.size)
    var chosen: RuleDiagnosis? = null

    ordered.forEachIndexed { index, rule ->
        val tier = tiers.getOrElse(index) { 1 }
        val diagnosis = diagnoseSingle(rule, tier, input, installed, usage)
        val shadowed = chosen != null && diagnosis.verdict == RuleVerdict.Matched
        val fixed = if (shadowed) diagnosis.copy(shadowed = true) else diagnosis
        items += fixed
        if (chosen == null && fixed.verdict == RuleVerdict.Matched) chosen = fixed
    }

    return DiagnosticsReport(
        input = input,
        inputUrl = input.takeIf { it.contains("://") || it.startsWith("www.") },
        empty = ordered.isEmpty(),
        items = items,
        chosen = chosen,
    )
}

private fun diagnoseSingle(
    rule: RuleConfig,
    tier: Int,
    text: String,
    installed: (String) -> Boolean,
    usage: Map<String, Int>,
): RuleDiagnosis {
    val hits = usage[rule.id] ?: 0
    if (!rule.enabled) return RuleDiagnosis(rule, tier, RuleVerdict.Disabled, hits = hits)

    val patterns = rule.triggerPatterns()
    val hitPattern = patterns.firstOrNull { pattern ->
        cachedRegex(trimWildcardsForDiagnostics(pattern))?.containsMatchIn(text) == true
    }
    if (hitPattern == null) {
        return RuleDiagnosis(rule, tier, RuleVerdict.TriggerMiss, hits = hits)
    }
    if (rule.target.packageName.isNotBlank() && !installed(rule.target.packageName)) {
        return RuleDiagnosis(rule, tier, RuleVerdict.TargetMissing, hitPattern = hitPattern, hits = hits)
    }

    val parameters = runCatching { rule.extractParameters(text) }.getOrDefault(emptyMap())
    if (rule.actionMode == RuleActionMode.ParseAndOpen) {
        val extractions = rule.extractionPatterns()
        if (extractions.isNotEmpty() && parameters.none { it.key.startsWith("r") }) {
            return RuleDiagnosis(rule, tier, RuleVerdict.ExtractMiss, hitPattern = hitPattern, hits = hits)
        }
    }
    val resolved = if (rule.target.template.isBlank()) {
        null
    } else {
        runCatching {
            rule.target.resolveTemplate(parameters + ("input" to text))
        }.getOrNull()
    }
    return RuleDiagnosis(
        rule = rule,
        tier = tier,
        verdict = RuleVerdict.Matched,
        hitPattern = hitPattern,
        parameters = parameters,
        resolvedUrl = resolved,
        hits = hits,
    )
}

/**
 * 与 [RuleEngine] 里的 `trimWildcards` 保持一致：诊断用的是同一套等价改写，
 * 否则会出现「诊断说命中、实际不命中」这种更难查的偏差。
 */
private fun trimWildcardsForDiagnostics(pattern: String): String {
    if (pattern.isEmpty() || pattern.contains('^') || pattern.contains('$')) return pattern
    var trimmed = pattern
    if (trimmed.startsWith(".*")) trimmed = trimmed.substring(2)
    if (trimmed.endsWith(".*")) trimmed = trimmed.dropLast(2)
    return trimmed.ifEmpty { pattern }
}

/**
 * 同层候选的排序在 [RuleUsageOrder] 里；
 * 跟踪参数清洗在 [TrackingParams] 里。
 * 这两个函数跑在每次复制的主链路上，刻意不放进本文件——
 * 本文件带着下面这条 `Regex` 静态实例，静态初始化一旦出问题，
 * 会把整条复制链路一起带崩（表现为 `NoClassDefFoundError: <类名>`）。
 */

/**
 * 规则库静态体检的一条发现。
 *
 * [diagnoseRules] 是「拿一段文本问：为什么这条没跳」，必须先有现场；而很多毛病
 * （正则写错、两条规则抢同一个链接、目标应用已经卸了）不用文本也能查出来，
 * 这类问题以前只能等用户碰上再说。这里补的就是这块的判定。
 */
enum class RuleAuditKind {
    /** 触发正则编译不过，这条规则永远不会命中。 */
    PatternInvalid,

    /** 和前面某条规则的正则完全一样，永远轮不到它。 */
    Shadowed,

    /** 模板里引用了第 N 个捕获组，但正则没有这么多组，跳转会缺参数。 */
    PlaceholderMissing,

    /** 目标应用没装，规则到这一条就只能退让。 */
    PackageMissing,
}

data class RuleAuditIssue(
    val ruleId: String,
    val ruleName: String,
    val kind: RuleAuditKind,
    /** 出问题的正则或包名，展示时原样带出来，方便直接去改。 */
    val detail: String = "",
    /** [RuleAuditKind.PlaceholderMissing] 用：模板要的第几个捕获组。 */
    val groupIndex: Int = 0,
)

/**
 * 模板里的捕获组占位符：写作 `${1}`，也容忍 `$1`。
 *
 * 用 lazy + runCatching 包一层，理由有两个：
 * 一是这类正则属于「锦上添花」的静态体检，真编译不过也只该让这一项检查失效；
 * 二是类的静态初始化只要抛一次，之后所有用到这个类的方法都会变成
 * `NoClassDefFoundError`，而这类体检代码本来不该有把主链路拖下水的资格。
 * 顺带把 `}` 写成 `\}`：裸 `}` 在部分正则实现上会被当成残缺的量词结尾。
 */
private val PLACEHOLDER: Regex? by lazy(LazyThreadSafetyMode.NONE) {
    runCatching { Regex("\\$\\{(\\d+)\\}|\\$(\\d+)") }.getOrNull()
}

/**
 * 把整个规则库过一遍，返回值得用户动手的发现（只查启用的规则）。
 *
 * 顺序跟着规则库走，同一条规则最多报一种问题：修完一处再回头看下一处，比一口气
 * 报五条更好处理。
 */
fun auditRules(rules: List<RuleConfig>, installed: Set<String>): List<RuleAuditIssue> {
    val issues = mutableListOf<RuleAuditIssue>()
    val seenTriggers = HashSet<String>()
    for (rule in rules) {
        if (!rule.enabled) continue
        val triggers = rule.triggerRegexes.map { it.trim() }.filter { it.isNotEmpty() }
            .ifEmpty { listOf(rule.matchRegex.trim()) }

        val invalid = triggers.firstOrNull { runCatching { Regex(it) }.isFailure }
        if (invalid != null) {
            issues += RuleAuditIssue(rule.id, rule.name, RuleAuditKind.PatternInvalid, invalid)
            continue
        }

        val shadowed = triggers.firstOrNull { !seenTriggers.add(it) }
        if (shadowed != null) {
            issues += RuleAuditIssue(rule.id, rule.name, RuleAuditKind.Shadowed, shadowed)
            continue
        }

        // 组数取所有触发器里最宽的那条：多触发器允许写法不同，只要有够用的就不算错
        val groupCount = triggers.mapNotNull { pattern -> runCatching { Regex(pattern).toPattern().matcher("").groupCount() }.getOrNull() }
            .maxOrNull() ?: 0
        val wanted = PLACEHOLDER?.findAll(rule.target.template)?.mapNotNull { match ->
            (match.groups[1]?.value ?: match.groups[2]?.value)?.toIntOrNull()
        }?.maxOrNull() ?: 0
        if (wanted > groupCount) {
            issues += RuleAuditIssue(
                ruleId = rule.id,
                ruleName = rule.name,
                kind = RuleAuditKind.PlaceholderMissing,
                detail = rule.target.template,
                groupIndex = wanted,
            )
            continue
        }

        val packageName = rule.target.packageName.trim()
        if (packageName.isNotEmpty() && packageName !in installed) {
            issues += RuleAuditIssue(rule.id, rule.name, RuleAuditKind.PackageMissing, packageName)
        }
    }
    return issues
}