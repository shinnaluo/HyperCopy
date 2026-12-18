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
