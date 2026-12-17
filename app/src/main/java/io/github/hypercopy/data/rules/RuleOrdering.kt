package io.github.hypercopy.data.rules

/**
 * 规则数组的分层与排序。
 *
 * 这三步原来都是 `RuleRepository` 里的私有函数：读起来要先在 500 行的仓库里翻，
 * 也没法单测——只能导入一次规则包看看列表对不对。它们其实不碰文件、不碰 Context，
 * 只靠 `DefaultRuleGroups` 的内置层推导，搬成顶层函数就能直接钉住行为。
 */

/**
 * 把旧的「每个网盘一组」并到统一的网盘链里，并按 云取 → 官方网盘 → 浏览器 排好层。
 *
 * 没有旧分组时原样返回（同一个对象），调用方可以据此判断「什么都没变」。
 */
internal fun mergeNetdiskChain(current: List<RuleConfig>): List<RuleConfig> {
    val chainId = DefaultRuleGroups.NETDISK_CHAIN
    val inside = current.filter { it.groupKey == chainId }
    val legacy = current.filter { it.groupKey?.startsWith("netdisk.") == true }
    if (legacy.isEmpty()) return current

    fun tierOf(rule: RuleConfig): Int = when {
        DefaultRuleGroups.isCloudFetchRule(rule) -> 1
        DefaultRuleGroups.isBrowserFallback(rule) -> 3
        else -> 2
    }

    val merged = (inside + legacy)
        .map { it to tierOf(it) }
        .sortedBy { it.second }
        .map { it.first }
    var lastTier = -1
    val normalized = merged.map { rule ->
        val tier = tierOf(rule)
        val priority = if (tier != lastTier) {
            lastTier = tier
            tier
        } else {
            0
        }
        rule.copy(groupKey = chainId, priority = priority)
    }
    val isChain = { rule: RuleConfig ->
        rule.groupKey == chainId || rule.groupKey?.startsWith("netdisk.") == true
    }
    // 合并结果插回原来第一条网盘规则的位置，别把整段挪到列表末尾
    val firstIndex = current.indexOfFirst(isChain)
    val rest = current.filterNot(isChain).toMutableList()
    rest.addAll(firstIndex.coerceIn(0, rest.size), normalized)
    return rest
}

/**
 * 按内置层级（[DefaultRuleGroups.inferTier]）把每组的层号归位并按层排序：
 * 网盘链 = 云取 → 官方网盘 → 浏览器；B站 = PiliPlus → 官方 → 国际版；抖音 = 抖音 → 极速版；
 * 磁力/电驴 = 115 → 云取 → 迅雷。
 *
 * 手点过 priority 的规则保留自己的层，不会被覆盖；导入后 priority 归零的规则也能立刻补回层号。
 * 没有变化时返回入参本身，调用方靠引用比较就能判断要不要落盘。
 */
internal fun applyPackageOrdering(current: List<RuleConfig>): List<RuleConfig> {
    val result = current.toMutableList()
    var changed = false
    val groupKeys = current.mapNotNull { it.groupKey }.distinct()
    for (groupKey in groupKeys) {
        val indices = result.indices.filter { result[it].groupKey == groupKey }
        if (indices.size < 2) continue
        val groupRules = indices.map { result[it] }
        // 这个组没有内置层级（普通单 App 组）就整体跳过
        if (groupRules.none { DefaultRuleGroups.inferTier(groupKey, it) > 0 }) continue
        val layered = groupRules.map { rule ->
            val tier = if (rule.priority > 0) rule.priority else DefaultRuleGroups.inferTier(groupKey, rule)
            if (tier == rule.priority) rule else rule.copy(priority = tier)
        }
        // sortedBy 是稳定排序：同层内保持用户原有顺序
        val sorted = layered.sortedBy { it.priority }
        indices.forEachIndexed { position, index ->
            if (result[index] != sorted[position]) {
                result[index] = sorted[position]
                changed = true
            }
        }
    }
    val compacted = compactPriorities(result, groupKeys)
    if (compacted !== result) changed = true
    if (!changed) return current
    return compacted
}

/**
 * 把每组的层号按数组顺序压实成 1、2、3…
 *
 * 运行时是顺着数组命中第一条就走，priority 只给界面分层用。两者一旦不一致，
 * 界面标「第三优先级」的那条可能反而是第一个被跳的。这里以数组顺序为准重编号，
 * 同层连续的多条仍然共用一层（网盘链里云取那几条就是并列候选）。
 *
 * 顺带修掉「删掉第一层后整组还叫第二、第三优先级、组标题的首选空着」：
 * 压实之后第一条自然回到第一优先级。
 */
internal fun compactPriorities(rules: List<RuleConfig>, groupKeys: List<String>): List<RuleConfig> {
    if (rules.isEmpty()) return rules
    val result = rules.toMutableList()
    var changed = false
    for (groupKey in groupKeys) {
        val indices = result.indices.filter { result[it].groupKey == groupKey }
        if (indices.isEmpty()) continue
        var tier = 1
        var lastOld = -1
        for (index in indices) {
            val rule = result[index]
            val old = rule.priority
            // 只在「明确换了一层」时进位；没写过 priority(0) 的跟着当前层走
            if (lastOld > 0 && old > 0 && old != lastOld) tier++
            lastOld = old
            if (rule.priority != tier) {
                result[index] = rule.copy(priority = tier)
                changed = true
            }
        }
    }
    return if (changed) result else rules
}

/**
 * 把一条新规则插到它自己那一组的最后一条之后。
 *
 * 原来新规则是 `currentRules + rule`，直接追加到整库末尾。看着没什么，实际有两个后果：
 * 同一组的规则在数组里不再相邻，而「同层按使用频率排序」只认相邻段——新加的这条永远
 * 不参与排序，用户会觉得那个开关对它无效；跨组顺序上它也排在所有规则之后，明明在自己
 * 组里标着第一优先级，实际却是最后一个被尝试的。
 *
 * 组还不存在（新建分组）就按老办法追加到末尾。
 */
internal fun insertIntoGroup(rules: List<RuleConfig>, rule: RuleConfig): List<RuleConfig> {
    val key = rule.groupKey
    if (key.isNullOrBlank()) return rules + rule
    val lastIndex = rules.indexOfLast { it.groupKey == key }
    if (lastIndex < 0) return rules + rule
    val result = ArrayList<RuleConfig>(rules.size + 1)
    result.addAll(rules.subList(0, lastIndex + 1))
    result += rule
    result.addAll(rules.subList(lastIndex + 1, rules.size))
    return result
}

/**
 * 按拖动结果重排所选分类里的规则，其它分类的位置原样不动。
 *
 * 顺序没变就把入参原样返回（同一个实例），调用方靠这个判断「这一趟其实没改东西」，
 * 别为了一次没落到实处的拖动作去写一遍整个规则库、再让 hook 侧重建一遍触发索引。
 *
 * [orderedIds] 里出现重复 id 时只认第一次，否则同一条规则会被填进两个位置，
 * 后面那条就被顶掉了。
 */
internal fun applyCategoryOrder(
    rules: List<RuleConfig>,
    categories: Set<RuleCategory>,
    orderedIds: List<String>,
): List<RuleConfig> {
    if (categories.isEmpty()) return rules
    val categoryRules = rules.filter { it.category in categories }
    if (categoryRules.isEmpty()) return rules
    val byId = categoryRules.associateBy { it.id }
    val seen = HashSet<String>(orderedIds.size)
    val orderedRules = ArrayList<RuleConfig>(categoryRules.size)
    for (id in orderedIds) {
        if (!seen.add(id)) continue
        byId[id]?.let { orderedRules += it }
    }
    for (rule in categoryRules) {
        if (rule.id !in seen) orderedRules += rule
    }
    if (orderedRules.map { it.id } == categoryRules.map { it.id }) return rules
    val iterator = orderedRules.iterator()
    return rules.map { rule ->
        if (rule.category in categories && iterator.hasNext()) iterator.next() else rule
    }
}
