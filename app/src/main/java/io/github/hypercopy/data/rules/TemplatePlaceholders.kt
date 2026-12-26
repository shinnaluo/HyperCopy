package io.github.hypercopy.data.rules

/**
 * 跳转模板里的 `${...}` 占位符体检。
 *
 * 引擎侧认不出的占位符一律清成空串（[RuleTarget.resolveTemplate]），这本身是对的兜底：
 * 宁可拼出缺参数的链接，也别把 `${xxx}` 原样带给目标 App。但对写规则的人来说那就是静默失败——
 * 模板里打成 `${urll}`、引用 `r1_3` 而第 1 条提取正则只有两组，点跳转只会打开一个少了一截的地址，
 * 界面上没有任何提示。这里在保存前把「一定取不到值」的占位符挑出来，交给编辑器提示一句。
 *
 * 只判定确定性问题：正则编译失败时组数未知，宁可不报也不误报。
 */
internal enum class TemplateIssueReason {
    /** 变量名不认识（拼错，或者本来就没有这个键）。 */
    UnknownKey,

    /** 序号超出提取正则的范围：`r2` 但只填了一条提取正则，或 `r1_3` 但只有两组。 */
    OutOfRange,
}

internal data class TemplateIssue(val key: String, val reason: TemplateIssueReason)

/** 内置变量：引擎一定会塞进参数表，与提取正则无关。 */
private val BUILTIN_TEMPLATE_KEYS = setOf("input", "redirectUrl", "code") + URL_PART_KEYS

private val TEMPLATE_PLACEHOLDER = Regex("""\$\{(raw:|urlenc:|url:)?([^}]+)\}""")
private val SEQUENCE_KEY = Regex("""^r(\d+)$""")
private val GROUP_KEY = Regex("""^r(\d+)_(\d+)$""")
private val LEGACY_KEY = Regex("""^p(\d+)$""")

/**
 * 挑出模板里取不到值的占位符，按首次出现顺序去重。
 *
 * @param extractionRegexes 编辑器里填的提取正则（没启用提取时传空表），只用来数捕获组
 */
internal fun templateIssues(template: String, extractionRegexes: List<String>): List<TemplateIssue> {
    val seen = LinkedHashSet<TemplateIssue>()
    val groupCounts = extractionRegexes.map(::captureGroupCountOrNull)
    // 有一条正则编译不过，总组数就是「不知道」：老键 ${p3} 按全部组数累加编号，
    // 这里若把编不过的那条按 0 算，总组数只会偏小，`${p2}` 这种明明取得到的写法会被
    // 误报越界——和上面「组数未知就不报」是同一条原则，老键这边以前漏了。
    val totalGroups = if (groupCounts.all { it != null }) groupCounts.sumOf { it!! } else null
    TEMPLATE_PLACEHOLDER.findAll(template).forEach { match ->
        // 变量名后面可能挂着变换后缀（`${r1_b64_dec}`），体检只看变量名本身
        val key = splitTransforms(match.groupValues[2]).first
        if (key.isEmpty() || key in BUILTIN_TEMPLATE_KEYS) return@forEach
        val issue = when {
            SEQUENCE_KEY.matches(key) -> {
                val index = SEQUENCE_KEY.matchEntire(key)!!.groupValues[1].toIntOrNull()
                if (index == null || index < 1 || index > extractionRegexes.size) {
                    TemplateIssue(key, TemplateIssueReason.OutOfRange)
                } else {
                    null
                }
            }

            GROUP_KEY.matches(key) -> {
                val groups = GROUP_KEY.matchEntire(key)!!.groupValues
                val patternIndex = groups[1].toIntOrNull()
                val groupIndex = groups[2].toIntOrNull()
                if (patternIndex == null || groupIndex == null ||
                    patternIndex < 1 || patternIndex > extractionRegexes.size
                ) {
                    // `r99999999999_1` 这种位数多到溢出的写法也要报越界，不能抛
                    TemplateIssue(key, TemplateIssueReason.OutOfRange)
                } else {
                    // null = 那条正则编译不过，组数不知道，不报
                    val count = groupCounts.getOrNull(patternIndex - 1)
                    when {
                        count == null -> null
                        groupIndex < 1 || groupIndex > count ->
                            TemplateIssue(key, TemplateIssueReason.OutOfRange)
                        else -> null
                    }
                }
            }

            LEGACY_KEY.matches(key) -> {
                val index = LEGACY_KEY.matchEntire(key)!!.groupValues[1].toIntOrNull()
                // 老键按全部提取正则的组数累加编号；总组数不知道时（有正则编译不过）不报
                if (index == null) {
                    TemplateIssue(key, TemplateIssueReason.OutOfRange)
                } else if (totalGroups == null) {
                    null
                } else if (index < 1 || index > totalGroups) {
                    TemplateIssue(key, TemplateIssueReason.OutOfRange)
                } else {
                    null
                }
            }

            else -> TemplateIssue(key, TemplateIssueReason.UnknownKey)
        }
        if (issue != null) seen += issue
    }
    return seen.toList()
}
