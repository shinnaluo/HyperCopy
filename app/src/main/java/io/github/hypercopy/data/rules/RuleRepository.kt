package io.github.hypercopy.data.rules

import android.content.Context
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** 云取 App：网盘类第一优先级。 */
private const val YUNGET_PACKAGE = "com.yunget.app"

/** 网盘类第三优先级：浏览器兜底。 */
private val BROWSER_PACKAGES = setOf("com.microsoft.emmx", "com.android.chrome")

class RuleRepository(private val context: Context) {
    fun readRules(): List<RuleConfig> {
        val file = rulesFile()
        if (!file.exists()) return emptyList()
        val modified = file.lastModified()
        val length = file.length()
        // 进程内缓存：同一份文件反复读取（一次复制会读 2~3 次）不再重复压盘+解析
        cachedRules?.let { cached ->
            if (cached.modified == modified && cached.length == length) return cached.rules
        }
        val rules = runCatching { rulesFromJson(file.readText()) }.getOrDefault(emptyList())
        cachedRules = RulesCache(modified, length, rules)
        return rules
    }

    fun saveRule(rule: RuleConfig) {
        // 新规则没有分组时按名称/包名自动归组，省得手动拖
        val normalized = if (rule.groupKey.isNullOrBlank()) {
            rule.copy(groupKey = DefaultRuleGroups.inferGroupKey(rule))
        } else {
            rule
        }
        val currentRules = readRules()
        val rules = if (currentRules.any { it.id == normalized.id }) {
            currentRules.map { if (it.id == normalized.id) normalized else it }
        } else {
            currentRules + normalized
        }
        persistRules(rules)
    }

    fun setRuleEnabled(ruleId: String, enabled: Boolean) {
        val rules = readRules().map { rule ->
            if (rule.id == ruleId) rule.copy(enabled = enabled) else rule
        }
        persistRules(rules)
    }

    fun deleteRules(ruleIds: Set<String>) {
        if (ruleIds.isEmpty()) return
        persistRules(readRules().filterNot { it.id in ruleIds })
    }

    /** 批量导入：同 id 覆盖，其余追加。返回新增与更新的条数。 */
    fun importRules(imported: List<RuleConfig>): RuleImportResult {
        if (imported.isEmpty()) return RuleImportResult(added = 0, updated = 0)
        val merged = readRules().toMutableList()
        var added = 0
        var updated = 0
        for (rule in imported) {
            val index = merged.indexOfFirst { it.id == rule.id }
            if (index >= 0) {
                merged[index] = rule
                updated++
            } else {
                merged.add(rule)
                added++
            }
        }
        persistRules(merged)
        // 云端规则包里没有分组信息，导入后按名称/包名补一轮
        autoAssignGroups { DefaultRuleGroups.inferGroupKey(it) }
        return RuleImportResult(added = added, updated = updated)
    }

    /**
     * 批量替换目标应用：把选中规则的 packageName 一次换掉，模板与正则原样保留。
     * 换 B 站/网盘这类有多条规则的平台时不用逐条改。
     */
    fun replaceTargetPackage(ruleIds: Set<String>, packageName: String): Int {
        if (ruleIds.isEmpty()) return 0
        var changed = 0
        val rules = readRules().map { rule ->
            if (rule.id in ruleIds && rule.target.packageName != packageName) {
                changed++
                rule.copy(target = rule.target.copy(packageName = packageName))
            } else {
                rule
            }
        }
        if (changed > 0) persistRules(rules)
        return changed
    }

    /** 给还没分组的规则补上分组，返回是否有改动。 */
    fun autoAssignGroups(infer: (RuleConfig) -> String): Boolean {
        val rules = readRules()
        var changed = false
        val updated = rules.map { rule ->
            if (rule.groupKey.isNullOrBlank()) {
                changed = true
                rule.copy(groupKey = infer(rule))
            } else {
                rule
            }
        }
        if (changed) persistRules(updated)
        return changed
    }

    /** 把选中的规则移动到指定分组（组内顺序为规则表顺序）。 */
    fun assignGroup(ruleIds: Set<String>, groupKey: String) {
        if (ruleIds.isEmpty()) return
        val rules = readRules().map { rule ->
            if (rule.id in ruleIds) rule.copy(groupKey = groupKey) else rule
        }
        persistRules(rules)
    }

    /**
     * 一键更换某个分组的跳转应用：组内所有规则统一换成这个包名，
     * 正则与模板不动。对应「网盘/B站这种有多条规则的平台一次切到另一个 App」。
     */
    fun replacePackageByGroup(groupKey: String, packageName: String): Int {
        var changed = 0
        val rules = readRules().map { rule ->
            if (rule.groupKey == groupKey && rule.target.packageName != packageName) {
                changed++
                rule.copy(target = rule.target.copy(packageName = packageName))
            } else {
                rule
            }
        }
        if (changed > 0) persistRules(rules)
        return changed
    }

    fun reorderRules(categories: Set<RuleCategory>, orderedRuleIds: List<String>) {
        if (categories.isEmpty() || orderedRuleIds.isEmpty()) return
        val currentRules = readRules()
        val categoryRules = currentRules.filter { it.category in categories }
        val orderedIds = orderedRuleIds.toSet()
        val orderedRules = orderedRuleIds.mapNotNull { ruleId -> categoryRules.firstOrNull { it.id == ruleId } } +
            categoryRules.filterNot { it.id in orderedIds }
        val categoryIterator = orderedRules.iterator()
        val rules = currentRules.map { rule ->
            if (rule.category in categories && categoryIterator.hasNext()) categoryIterator.next() else rule
        }
        persistRules(rules)
    }

    /**
     * 把网盘类各平台组合并成一条统一优先级链：
     * 第一层「云取」这类聚合解析 App → 第二层各官方网盘 App → 第三层浏览器兜底。
     * 合并后组内顺序与原来的「组内退让」等价，只是从「每个 App 一条链」变成「整个网盘类一条链」。
     */
    fun mergeNetdiskChain(): Boolean {
        val current = readRules()
        val chainId = DefaultRuleGroups.NETDISK_CHAIN
        val inside = current.filter { it.groupKey == chainId }
        val legacy = current.filter { it.groupKey?.startsWith("netdisk.") == true }
        if (legacy.isEmpty()) return false

        fun tierOf(rule: RuleConfig): Int = when {
            rule.target.packageName == YUNGET_PACKAGE || rule.name.contains("云取") -> 1
            rule.target.packageName in BROWSER_PACKAGES ||
                rule.name.contains("浏览器") || rule.name.contains("Edge", ignoreCase = true) -> 3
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
        val firstIndex = current.indexOfFirst(isChain)
        val rest = current.filterNot(isChain).toMutableList()
        rest.addAll(firstIndex.coerceIn(0, rest.size), normalized)
        persistRules(rest)
        return true
    }

    /**
     * 按 [DefaultRuleGroups.priorityOrderOf] 给「一组的多个 App」自动分层：
     * 组内顺序排成 PiliPlus → 官方 → 国际版，没设过层的规则按 App 在顺序表里的位置补 priority。
     * 已经手点过第一优先级的规则保留自己的层，不会被覆盖；新导入的规则也能补齐。
     */
    fun applyPackageOrdering(): Boolean {
        val current = readRules()
        val result = current.toMutableList()
        var changed = false
        val groupKeys = current.mapNotNull { it.groupKey }.distinct()
        for (groupKey in groupKeys) {
            val order = DefaultRuleGroups.priorityOrderOf(groupKey)
            if (order.isEmpty()) continue
            val indices = result.indices.filter { result[it].groupKey == groupKey }
            if (indices.size < 2) continue
            val groupRules = indices.map { result[it] }
            fun rank(rule: RuleConfig): Int {
                val index = order.indexOf(rule.target.packageName)
                return if (index >= 0) index else order.size
            }
            // 手点过的层（priority > 0）保留，其余按 App 顺序补
            val layered = groupRules.map { rule ->
                val tier = if (rule.priority > 0) rule.priority else rank(rule) + 1
                if (tier == rule.priority) rule else rule.copy(priority = tier)
            }
            val sorted = layered.withIndex()
                .sortedWith(
                    compareBy(
                        { it.value.priority },
                        { if (groupRules[it.index].priority > 0) 0 else 1 },
                        { it.index },
                    ),
                )
                .map { it.value }
            indices.forEachIndexed { position, index ->
                if (result[index] != sorted[position]) {
                    result[index] = sorted[position]
                    changed = true
                }
            }
        }
        if (!changed) return false
        persistRules(result)
        return true
    }

    /**
     * 按 App 把某组里的目标提到第一优先级：该包名的所有规则一起移到组首并标成第 1 层。
     * 原来的第一层规则仍留在第一层，成为同层候选（引擎会跳过没装的包）。
     */
    fun setAppFirstPriority(groupKey: String, packageName: String): Boolean {
        if (packageName.isBlank()) return false
        val current = readRules()
        val groupRules = current.filter { it.groupKey == groupKey }
        if (groupRules.isEmpty()) return false
        val moving = groupRules.filter { it.target.packageName == packageName }
        if (moving.isEmpty()) return false
        // 已经在组首就不用动
        if (groupRules.take(moving.size).all { it.target.packageName == packageName }) return false
        val movingIds = moving.map { it.id }.toSet()
        val rest = current.filterNot { it.id in movingIds }
        val insertAt = rest.indexOfFirst { it.groupKey == groupKey }
        val mutable = rest.toMutableList()
        mutable.addAll(
            if (insertAt < 0) mutable.size else insertAt,
            moving.map { it.copy(priority = 1) },
        )
        persistRules(mutable)
        return true
    }

    /**
     * 把组内某条规则提升到第一优先级：
     * - 已经在第一优先级里 → 挪到该层最前面（成为首选）；
     * - 还在后面的层 → 设成第一优先级，并插到第一优先级末尾，成为同层的候选 App。
     * 规则引擎按顺序跳过没装的包，所以同一层放多个候选 = 「云取没装就看云溪」。
     */
    fun setFirstPriority(groupKey: String, ruleId: String): Boolean {
        val currentRules = readRules()
        val groupRules = currentRules.filter { it.groupKey == groupKey }
        val first = groupRules.firstOrNull() ?: return false
        val target = groupRules.firstOrNull { it.id == ruleId } ?: return false
        if (groupRules.size == 1) return false
        val mutable = currentRules.toMutableList()
        // 第一层显式化：把组首那条标成 priority = 1，后面才知道谁跟它同层
        if (first.priority != 1) {
            val firstIndex = mutable.indexOfFirst { it.id == first.id }
            if (firstIndex >= 0) mutable[firstIndex] = mutable[firstIndex].copy(priority = 1)
        }
        val wasFirstTier = target.priority == 1 || target.id == first.id
        if (wasFirstTier && target.id == first.id) return false
        val targetIndex = mutable.indexOfFirst { it.id == ruleId }
        if (targetIndex < 0) return false
        val moved = mutable.removeAt(targetIndex).copy(priority = 1)
        val remaining = mutable.filter { it.groupKey == groupKey }
        val insertIndex = if (wasFirstTier) {
            remaining.firstOrNull()?.let { rest -> mutable.indexOfFirst { it.id == rest.id } }
        } else {
            remaining.lastOrNull { it.priority == 1 }?.let { tail -> mutable.indexOfFirst { it.id == tail.id } + 1 }
        } ?: mutable.indexOfFirst { it.groupKey == groupKey }
        mutable.add(insertIndex.coerceIn(0, mutable.size), moved)
        persistRules(mutable)
        return true
    }

    /**
     * 给某个平台组补一个候选应用：复制组内第一条规则（匹配条件与模板不变），只换目标包名，
     * 插到第一优先级末尾。引擎找不到上一个候选的包时会自动退到它。
     */
    fun addGroupVariant(groupKey: String, packageName: String, displayName: String): RuleConfig? {
        val currentRules = readRules()
        val groupRules = currentRules.filter { it.groupKey == groupKey }
        val source = groupRules.firstOrNull() ?: return null
        if (groupRules.any { it.target.packageName == packageName }) return null
        val mutable = currentRules.toMutableList()
        if (source.priority != 1) {
            val sourceIndex = mutable.indexOfFirst { it.id == source.id }
            if (sourceIndex >= 0) mutable[sourceIndex] = mutable[sourceIndex].copy(priority = 1)
        }
        val variant = source.copy(
            id = "gv_" + System.currentTimeMillis().toString() + "_" + packageName.hashCode().toUInt().toString(),
            name = displayName.ifBlank { packageName },
            target = source.target.copy(packageName = packageName),
            groupKey = groupKey,
            priority = 1,
        )
        val remaining = mutable.filter { it.groupKey == groupKey }
        val tail = remaining.lastOrNull { it.priority == 1 }
        val insertIndex = if (tail != null) mutable.indexOfFirst { it.id == tail.id } + 1 else mutable.indexOfFirst { it.groupKey == groupKey }
        mutable.add(insertIndex.coerceIn(0, mutable.size), variant)
        persistRules(mutable)
        return variant
    }

    fun persistRules(rules: List<RuleConfig>) {
        val file = rulesFile()
        file.writeText(rulesToJson(rules))
        cachedRules = RulesCache(file.lastModified(), file.length(), rules)
        // 规则变了就顺手把 hook 侧的触发索引刷新一遍
        TriggerIndexSync.sync(context)
        ruleChanges.tryEmit(Unit)
    }

    private fun rulesFile() = context.filesDir.resolve(RULES_FILE_NAME)

    private data class RulesCache(
        val modified: Long,
        val length: Long,
        val rules: List<RuleConfig>,
    )

    companion object {
        private val ruleChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val changes = ruleChanges.asSharedFlow()

        @Volatile
        private var cachedRules: RulesCache? = null

        const val RULES_FILE_NAME = "rules.json"
    }
}
