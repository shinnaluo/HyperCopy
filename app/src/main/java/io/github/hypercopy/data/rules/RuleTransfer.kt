/**
 * 规则的批量导入导出。导出格式与应用私有 rules.json 完全一致（version + rules），
 * 因此导出的文件既能发给他处修改，也能原样导回。
 */
package io.github.hypercopy.data.rules

import android.content.Context
import io.github.hypercopy.R
import io.github.hypercopy.data.FileStamp
import org.json.JSONArray
import org.json.JSONObject

/**
 * 导入计划：解析并清洗后的规则、被跳过的规则说明，以及包里带的分组定义。
 *
 * [groups] 是后加的：早先导出的规则包只有 `rules`，一条规则都不带所属分组，
 * 换台设备导进去全落成「未分组」。1.378 起导出会带上用到的分组，老包解析出来是空表。
 */
data class RuleImportPlan(
    val rules: List<RuleConfig>,
    val skipped: List<String>,
    val groups: List<RuleGroupDef> = emptyList(),
)

/**
 * 导入结果，用于给用户一个明确反馈。
 *
 * [unchanged] 是「文件里有、本地也一模一样」的条数：导入是增量合并，这些条目既不会被覆盖也不会被删掉。
 */
data class RuleImportResult(
    val added: Int,
    val updated: Int,
    val unchanged: Int = 0,
    /** 包里带着、本地还没有的分组数：导入时会一并建好。 */
    val groupsAdded: Int = 0,
)

/** 确认框里最多摆几条被跳过的条目：再多就把按钮挤出屏幕。 */
const val RULE_IMPORT_SKIP_PREVIEW = 5

/** 跳过条目的预览：前面几条原样给出，剩下的只报个数。 */
data class RuleSkipPreview(val lines: List<String>, val rest: Int)

/**
 * 被跳过的条目该怎么摆。
 *
 * 以前确认框只说「会跳过 N 条」，用户看不到是哪几条、为什么——真出问题（比如某条正则写坏）
 * 只能靠事后翻记录。这里把「摆几条、还剩几条」收成纯函数，两处导入弹窗共用。
 */
fun ruleSkipPreview(skipped: List<String>, limit: Int = RULE_IMPORT_SKIP_PREVIEW): RuleSkipPreview =
    RuleSkipPreview(
        lines = skipped.take(limit),
        rest = (skipped.size - limit).coerceAtLeast(0),
    )

/**
 * 「一条都没能导入」时该拿哪条原因说话；null 表示包里本来就没有规则。
 *
 * 两种空是完全不同的事：文件里确实没有规则（空数组、选错了文件），和文件里有几十条、
 * 但每条都被正则/目标校验挡了下来。以前两者都只报一句「没有可导入的规则」，
 * 用户手里那份文件明明有内容，却看不出是哪一条、为什么。这里把「拿第一条被跳过原因」
 * 收成纯函数，好让两个导入入口说同一句话，也能单独测。
 */
fun firstSkipReason(skipped: List<String>): String? =
    skipped.firstOrNull { it.isNotBlank() }

object RuleTransfer {
    const val MIME_TYPE = "application/json"

    /** 默认文件名，例如 hypercopy-rules-20261206-1030.json */
    fun defaultFileName(now: Long = System.currentTimeMillis()): String =
        FileStamp.fileName("hypercopy-rules", "json", now)

    /**
     * 导出全部规则，附带导出时间便于排查版本。rulesFromJson 会忽略额外字段。
     *
     * [groups] 非空时一并写进 `groups` 段：规则本身只记 `groupKey` 字符串，分组名、大类、
     * 组间顺序都在另一份 `rule_groups.json` 里。不带分组的话，对方设备上这些规则
     * 只能按名称/包名重新推断，自定义分组名和顺序全丢。
     */
    fun exportBundle(
        rules: List<RuleConfig>,
        now: Long = System.currentTimeMillis(),
        groups: List<RuleGroupDef> = emptyList(),
    ): String {
        val root = JSONObject(rulesToJson(rules))
            .put("exportedAt", now)
            .put("exportedBy", "HyperCopy")
        if (groups.isNotEmpty()) {
            root.put("groups", JSONArray().also { array ->
                groups.forEach { group ->
                    array.put(
                        JSONObject()
                            .put("id", group.id)
                            .put("name", group.name)
                            .put("categoryId", group.categoryId)
                            .put("sort", group.sort),
                    )
                }
            })
        }
        return root.toString(2)
    }

    /**
     * 这些规则实际用到的分组。导出只带用得到的：整张分组表（内置三十多个组）塞进
     * 分享一条规则的文本里太重，对方也不需要自己没规则的那些组。
     */
    fun groupsFor(rules: List<RuleConfig>, all: List<RuleGroupDef>): List<RuleGroupDef> {
        val keys = rules.mapNotNull { it.groupKey?.takeIf(String::isNotBlank) }.toSet()
        if (keys.isEmpty()) return emptyList()
        return all.filter { it.id in keys }
    }

    /**
     * 包里哪些分组是本地没有的。同 id 或同名的都算「已经有了」：
     * 两台设备各自建过同名组（id 不同）时不该再冒出第二个同名组。
     */
    fun pendingGroups(imported: List<RuleGroupDef>, existing: List<RuleGroupDef>): List<RuleGroupDef> =
        imported.filter { incoming ->
            incoming.id.isNotBlank() && existing.none {
                it.id == incoming.id || it.name.equals(incoming.name, ignoreCase = true)
            }
        }

    /**
     * 规则身上的 `groupKey` 指向的是「导出那台设备」的分组 id。
     *
     * 两台设备各自建过同名组时（用户在两台机器上都建了「我的网盘」），
     * [pendingGroups] 会因为「同名算已有」不再建这一组，而规则挂的还是包里那个 id ——
     * 组明明能对上却没对上，导进来全落「未分组」，本地那个同名组空着。
     *
     * 这里给出「包里 id → 本地 id」的换算表：本地已有同 id 的不动（本来就对），
     * 本地没有这个 id、但有同名组的，改成挂到本地那个组。
     */
    internal fun groupKeyRemap(
        packGroups: List<RuleGroupDef>,
        localGroups: List<RuleGroupDef>,
    ): Map<String, String> {
        if (packGroups.isEmpty() || localGroups.isEmpty()) return emptyMap()
        val localIds = localGroups.map { it.id }.toSet()
        val remap = mutableMapOf<String, String>()
        for (pack in packGroups) {
            if (pack.id.isBlank() || pack.id in localIds) continue
            val name = pack.name.trim()
            if (name.isEmpty()) continue
            val local = localGroups.firstOrNull {
                it.id.isNotBlank() && it.name.trim().equals(name, ignoreCase = true)
            } ?: continue
            remap[pack.id] = local.id
        }
        return remap
    }

    /** 按 [groupKeyRemap] 把规则改挂到本地同名组上；没有可换算的条目时原样返回。 */
    fun remapGroupKeys(
        rules: List<RuleConfig>,
        packGroups: List<RuleGroupDef>,
        localGroups: List<RuleGroupDef>,
    ): List<RuleConfig> {
        val remap = groupKeyRemap(packGroups, localGroups)
        if (remap.isEmpty()) return rules
        return rules.map { rule ->
            val mapped = rule.groupKey?.let { remap[it] }
            if (mapped == null) rule else rule.copy(groupKey = mapped)
        }
    }

    /**
     * 解析导入内容并做一次基础清洗：
     * 正则无法编译、名称与目标都为空、同批内 id 重复的规则会被跳过，
     * 避免一条坏规则让整次导入失败。
     */
    fun planImport(text: String, context: Context): RuleImportPlan {
        val parsed = rulesFromJson(text)
        val groups = ruleGroupsFromPack(text)
        val accepted = mutableListOf<RuleConfig>()
        val skipped = mutableListOf<String>()
        val seenIds = mutableSetOf<String>()
        for (rule in parsed) {
            val label = rule.name.ifBlank {
                rule.id.ifBlank { context.getString(R.string.rule_import_unnamed) }
            }
            val reason = invalidReason(rule, context)
            if (reason != null) {
                skipped.add("$label：$reason")
                continue
            }
            if (!seenIds.add(rule.id)) {
                skipped.add(context.getString(R.string.rule_import_duplicate_id, label))
                continue
            }
            accepted.add(rule)
        }
        return RuleImportPlan(accepted, skipped, groups)
    }

    /**
     * 导入前先算一遍：这批规则里有多少会新增、多少会覆盖本地旧条目、多少本地已经有且完全一样。
     *
     * 判定顺序和 [RuleRepository.importRules] 完全一致（同 id 优先，其次「名称 + 目标包名 + 匹配正则」），
     * 所以确认框里给出的数字就是点下去之后真实发生的结果。
     */
    fun countImport(
        plan: RuleImportPlan,
        existing: List<RuleConfig>,
        existingGroups: List<RuleGroupDef> = emptyList(),
    ): RuleImportResult {
        val pool = existing.toMutableList()
        var added = 0
        var updated = 0
        var unchanged = 0
        // 算账要按「换算后的 groupKey」来：真正落盘时也是改挂到本地同名组的，
        // 否则确认框会把「其实一模一样」的规则算成覆盖，而覆盖完又没变化
        val rules = remapGroupKeys(plan.rules, plan.groups, existingGroups)
        for (rule in rules) {
            val index = indexOfSameRule(pool, rule)
            when {
                index < 0 -> {
                    pool.add(rule)
                    added++
                }
                else -> {
                    // 覆盖时要保留本地的开关状态，计数也得按同一份结果算，
                    // 否则确认框说「覆盖 1 条」、点下去却什么也没变
                    val merged = keepLocalEnabled(rule, pool[index])
                    if (merged == pool[index]) {
                        unchanged++
                    } else {
                        pool[index] = merged
                        updated++
                    }
                }
            }
        }
        return RuleImportResult(
            added = added,
            updated = updated,
            unchanged = unchanged,
            groupsAdded = pendingGroups(plan.groups, existingGroups).size,
        )
    }

    /**
     * 覆盖一条已有规则时，开关状态沿用本地那份。
     *
     * `enabled` 是唯一纯属「用户意愿」的字段：他把某条规则手动关掉（跳错了、不想用），
     * 之后导入一份新的规则包/下载一条云端规则，本意是拿新内容，不是让被关掉的规则自己复活。
     * 内容（正则、模板、目标）仍然按新的那份覆盖。
     */
    internal fun keepLocalEnabled(incoming: RuleConfig, existing: RuleConfig): RuleConfig =
        if (existing.enabled == incoming.enabled) incoming else incoming.copy(enabled = existing.enabled)

    /**
     * 两条规则的内容是否完全一致，只放过 [RuleConfig.updatedAt] 这一个字段。
     *
     * 调用方（[RuleRepository.mergeRule]）在比较前一定会把 incoming 的 updatedAt 刷成当前时间，
     * 直接比 data class 就永远不相等：「本地已经一模一样」这一档从来没被走到，云端重复下载
     * 一条已装过的规则每次都报「已添加」，用户以为列表里会多出一条。id 不参与比较——同一条规则
     * 从不同来源来，id 本来就可能是「真实 id」和「cloud_xxx」两种。
     */
    internal fun sameContent(incoming: RuleConfig, existing: RuleConfig): Boolean =
        incoming.copy(id = existing.id, updatedAt = existing.updatedAt) == existing

    /**
     * 规则名的比对主干：包名 + 去掉「（云取）」「(云下载)」这类括号备注的名字。
     *
     * 云端规则叫「115分享链接」，从规则包导入的同一条常带括号备注，全名必然对不上。
     * 云端列表的「已安装」判定与这里的写入判重必须共用这一套口径，否则一边说「已装」、
     * 另一边当成新规则再插一份。
     */
    internal fun ruleNameKey(name: String, packageName: String): String =
        packageName + "|" + name.substringBefore('（').substringBefore('(').trim().lowercase()

    /**
     * 同一条规则的三条判定路径：先比 id，再比「名称 + 目标包名 + 匹配正则」，
     * 最后比「包名 + 名字主干 + 匹配正则」。
     *
     * 云端规则页下载的规则 id 是 `cloud_link_文件名`，导入包里是规则原始 id，
     * 同一条规则走两条路径会变成两份，所以 id 对不上时还要按内容再认一次；
     * 而两边名字带不带括号备注又不一样，所以全名之外再兜一层名字主干。
     */
    internal fun indexOfSameRule(existing: List<RuleConfig>, rule: RuleConfig): Int {
        val byId = existing.indexOfFirst { it.id == rule.id }
        if (byId >= 0) return byId
        val byFullName = existing.indexOfFirst {
            it.name == rule.name &&
                it.target.packageName == rule.target.packageName &&
                it.matchRegex == rule.matchRegex
        }
        if (byFullName >= 0) return byFullName
        // 正则也要一起比：只按名字主干认，会把「同名不同正则」的两条规则错并成一条
        val key = ruleNameKey(rule.name, rule.target.packageName)
        return existing.indexOfFirst {
            ruleNameKey(it.name, it.target.packageName) == key && it.matchRegex == rule.matchRegex
        }
    }

    private fun invalidReason(rule: RuleConfig, context: Context): String? {
        if (rule.name.isBlank() && rule.id.isBlank()) return context.getString(R.string.rule_import_missing_name)
        if (rule.target.packageName.isBlank() && rule.target.template.isBlank()) {
            return context.getString(R.string.rule_import_missing_target)
        }
        val patterns = rule.triggerPatterns() + rule.extractionPatterns()
        for (pattern in patterns) {
            if (runCatching { Regex(pattern) }.isFailure) {
                return context.getString(R.string.rule_import_bad_regex, pattern)
            }
        }
        return null
    }
}

/**
 * 从规则包里读分组段。老包没有这一段，返回空表——调用方据此跳过合并。
 *
 * 只挑 id 和名字都有的：分组是拿来给 groupKey 指路的，缺一个都没法用。
 * 大类认不出来时不在这里丢，落到「其他」由 [RuleGroupRepository.merge] 兜。
 */
internal fun ruleGroupsFromPack(text: String): List<RuleGroupDef> {
    val trimmed = text.trim()
    if (trimmed.isEmpty() || trimmed.startsWith("[")) return emptyList()
    val array = runCatching { JSONObject(trimmed).optJSONArray("groups") }.getOrNull() ?: return emptyList()
    val seen = mutableSetOf<String>()
    return buildList {
        for (index in 0 until array.length()) {
            val item = array.optJSONObject(index) ?: continue
            val id = item.optString("id").trim()
            val name = item.optString("name").trim()
            if (id.isEmpty() || name.isEmpty() || !seen.add(id)) continue
            add(
                RuleGroupDef(
                    id = id,
                    name = name,
                    categoryId = item.optString("categoryId").trim(),
                    sort = item.optInt("sort", index),
                ),
            )
        }
    }
}
