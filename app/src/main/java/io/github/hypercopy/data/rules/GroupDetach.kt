package io.github.hypercopy.data.rules

/**
 * 分组被删掉之后，把组里那些规则的 `groupKey` 清空。
 *
 * 不清的话，这些规则在界面上确实显示成「未分组」（列表按 `groupKey` 找不到分组就兜底），
 * 但库里仍挂着一条指向**已不存在的分组**的 key：
 *
 * - 删除时的提示写的是「组内 N 条规则会移到「其他」」，实际上只是显示成了「其他」，
 *   数据里还认着那个组。分组日后被重新创建（恢复备份、重新导入分组表），这些规则会自己
 *   跳回那个组——用户删过一次的东西又回来了；
 * - 导出规则包时会把悬空 key 一起带走，导到别的设备上同样指向一个不存在的组。
 *
 * 只动 `groupKey`，其余字段原样保留。
 */
internal fun detachGroupKey(rules: List<RuleConfig>, groupId: String): List<RuleConfig> {
    if (groupId.isBlank()) return rules
    return rules.map { rule -> if (rule.groupKey == groupId) rule.copy(groupKey = null) else rule }
}

/**
 * 一条规则该挂回哪个分组：整包恢复后重判悬空 `groupKey` 时用。
 *
 * [DefaultRuleGroups.inferGroupKey] 只认内置表，吐出来的是内置 id；用户的分组表可能
 * 早就不是内置那份了：
 * - 推断出来的组还在表里 → 就用它；
 * - 组被删掉、又用别的 id 重建了同名组 → 认名字挂回去，别让这条规则凭空「未分组」；
 * - 表里连同名组都没有 → 返回 `null`。宁可留空也不写一条新的悬空引用：
 *   悬空 key 在界面上同样是「未分组」，可那个组日后一旦被重建（恢复备份、重新导入分组表），
 *   这些规则会自己跳回去——这正是 [detachGroupKey] 要防的事。
 */
internal fun realignGroupKey(rule: RuleConfig, groups: List<RuleGroupDef>): String? {
    val inferred = DefaultRuleGroups.inferGroupKey(rule)
    if (groups.any { it.id == inferred }) return inferred
    val name = DefaultRuleGroups.builtinNameOf(inferred) ?: return null
    return groups.firstOrNull { it.id.isNotBlank() && it.name.trim().equals(name.trim(), ignoreCase = true) }?.id
}

/**
 * 一批规则按当前分组表重判一次（[realignGroupKey] 的批量版）。
 *
 * 已经指向真实存在的组、或者本来就没挂组的，原样保留；悬空的按 [realignGroupKey] 认回去，
 * 认不出就留空。用在「规则还没入库、但得先洗一遍」的路径上：恢复上次清空快照、整包覆盖。
 *
 * 这几条路径原来都是直接 `rule.copy(groupKey = inferGroupKey(rule))`，只认内置表；
 * 恢复出来的规则是「清空那一刻」的样子，而分组表是「现在」的样子——中间删过的组，
 * 合回去就是一条指向不存在分组的悬空 key：界面看着像未分组，按组改目标、按组排序却全都匹配不上，
 * 而且那个组日后一旦被重建（恢复备份、重新导入分组表），这些规则会自己跳回去。
 *
 * @return 有改动时返回新列表；一条都不用动时原样返回入参（调用方据此跳过一次写盘）
 */
internal fun realignGroupKeysOf(rules: List<RuleConfig>, groups: List<RuleGroupDef>): List<RuleConfig> {
    if (rules.isEmpty() || groups.isEmpty()) return rules
    val known = groups.map { it.id }.toSet()
    var changed = false
    val realigned = rules.map { rule ->
        val key = rule.groupKey
        if (key.isNullOrBlank() || key in known) {
            rule
        } else {
            changed = true
            rule.copy(groupKey = realignGroupKey(rule, groups))
        }
    }
    return if (changed) realigned else rules
}
