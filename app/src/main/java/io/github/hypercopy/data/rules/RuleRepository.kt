package io.github.hypercopy.data.rules

import android.content.Context
import io.github.hypercopy.HyperLog
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** 云取 App：网盘类第一优先级。 */
private const val YUNGET_PACKAGE = "com.yunget.app"

/** 网盘类第三优先级：浏览器兜底。 */
private val BROWSER_PACKAGES = setOf("com.microsoft.emmx", "com.android.chrome")

/**
 * 规则包里已经下线、但老设备上还残留的规则 id。
 * 新增下线规则时只往这里加，不要删旧值——升级路径可能跨好几个版本。
 */
private val LEGACY_RULE_IDS = setOf(
    "databox_15", // v1.20 之前的「阿里云盘」，已被「阿里云盘分享」替代
)

class RuleRepository(private val context: Context) {
    /** 一次复制会连着读 2~3 次规则文件；500ms 内直接复用上次结果，连三次 stat 都省掉。 */
    @Volatile
    private var statCache: StatCache? = null

    fun readRules(): List<RuleConfig> {
        // 有写盘任务在排队/执行时，内存里的那份才是最新，别拿旧文件覆盖回去
        val cached = cachedRules
        if (cached != null && pendingWrites.get() > 0) return cached.rules
        val now = System.currentTimeMillis()
        statCache?.let { hit ->
            if (now - hit.at < STAT_CACHE_TTL_MILLIS) return hit.rules
        }
        val file = rulesFile()
        if (!file.exists()) {
            statCache = StatCache(now, emptyList())
            return emptyList()
        }
        val modified = file.lastModified()
        val length = file.length()
        // 进程内缓存：同一份文件反复读取（一次复制会读 2~3 次）不再重复压盘+解析
        cached?.let { snapshot ->
            if (snapshot.modified == modified && snapshot.length == length) {
                statCache = StatCache(now, snapshot.rules)
                return snapshot.rules
            }
        }
        val rules = runCatching { rulesFromJson(file.readText()) }.getOrDefault(emptyList())
        cachedRules = RulesCache(modified, length, rules)
        statCache = StatCache(now, rules)
        return rules
    }

    fun saveRule(rule: RuleConfig) {
        // 新规则没有分组时按名称/包名自动归组，省得手动拖
        val grouped = if (rule.groupKey.isNullOrBlank()) {
            rule.copy(groupKey = DefaultRuleGroups.inferGroupKey(rule))
        } else {
            rule
        }
        // 记一下内容变更时间，规则包做版本对比时靠它判断哪条改过
        val normalized = grouped.copy(updatedAt = System.currentTimeMillis())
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

    /**
     * 按 id 和内容双重判定写入一条规则，专给「云端下载」这类外部来源用。
     *
     * [saveRule] 只认 id：云端规则的 id 是 `cloud_link_文件名`，同一条规则如果之前是从
     * 规则包导入的（真实 id），再下载一次就会在列表里多出一份一模一样的。这里补一次内容判定，
     * 命中就原地覆盖。返回 true 表示本地规则确实变了，false 表示内容相同、什么都没写。
     */
    fun mergeRule(rule: RuleConfig): Boolean {
        val grouped = if (rule.groupKey.isNullOrBlank()) {
            rule.copy(groupKey = DefaultRuleGroups.inferGroupKey(rule))
        } else {
            rule
        }
        val normalized = grouped.copy(updatedAt = System.currentTimeMillis())
        val current = readRules().toMutableList()
        val index = RuleTransfer.indexOfSameRule(current, normalized)
        if (index >= 0) {
            if (current[index] == normalized) return false
            current[index] = normalized
        } else {
            current.add(normalized)
        }
        persistRules(current)
        return true
    }

    /** 整包备份恢复用：用备份里的规则整体替换本地规则，语义是「回到备份那一刻」。 */
    fun replaceAll(rules: List<RuleConfig>): Int {
        val removed = (readRules().map { it.id }.toSet() - rules.map { it.id }.toSet()).size
        persistRules(rules)
        autoAssignGroups { DefaultRuleGroups.inferGroupKey(it) }
        // 备份里没有的规则等于被删掉了，计数表跟着收一遍
        RuleUsageStore.retainOnly(context, rules.map { it.id }.toSet())
        return removed
    }

    /**
     * 批量启用 / 停用。只落一次盘，别在循环里调 [setRuleEnabled]。
     *
     * @return 实际改动的条数，全是同一个状态时返回 0，调用方也没什么可提示的。
     */
    fun setRulesEnabled(ruleIds: Set<String>, enabled: Boolean): Int {
        if (ruleIds.isEmpty()) return 0
        var changed = 0
        val rules = readRules().map { rule ->
            if (rule.id in ruleIds && rule.enabled != enabled) {
                changed++
                rule.copy(enabled = enabled)
            } else {
                rule
            }
        }
        if (changed > 0) persistRules(rules)
        return changed
    }

    fun deleteRules(ruleIds: Set<String>) {
        if (ruleIds.isEmpty()) return
        // 删完顺手压实层号：删掉第一层的那个 App 之后，剩下的应该顺位回到第一优先级
        val remaining = readRules().filterNot { it.id in ruleIds }
        persistCompacted(remaining)
        // 「清空规则库」也走这里：删掉的 id 不该继续占着历史命中
        RuleUsageStore.retainOnly(context, remaining.map { it.id }.toSet())
    }

    /**
     * 清空/批量删除之前把当前整库留一份快照，出错了能一键还原。
     *
     * 「清空规则库」是不可逆动作，之前点确定就直接没了；这里在写盘前把整库抄到
     * filesDir 下的一份 JSON 里（覆盖上一份，只留最近一次），再从「更多」里恢复。
     * 同步写：文件就几十 KB，且必须在清空之前落盘，异步排队反而可能顺序反了。
     *
     * @return 快照里的规则条数，0 表示当时本来就没规则，没留快照。
     */
    fun snapshotBeforeClear(): Int {
        val current = readRules()
        if (current.isEmpty()) return 0
        val written = runCatching {
            snapshotFile().writeText(rulesToJson(current))
        }.isSuccess
        if (!written) {
            HyperLog.d("RuleRepository", "write clear snapshot failed")
            return 0
        }
        return current.size
    }

    /** 最近一次清空前的快照条数；0 表示没有可恢复的内容。 */
    fun clearSnapshotSize(): Int {
        val file = snapshotFile()
        if (!file.exists()) return 0
        return runCatching { rulesFromJson(file.readText()).size }.getOrDefault(0)
    }

    /**
     * 把快照里的规则合并回来（增量，不覆盖现在的规则），成功后删掉快照，避免重复恢复。
     *
     * @return 恢复的条数，0 表示快照不存在或已经一样了。
     */
    fun restoreClearSnapshot(): Int {
        val file = snapshotFile()
        if (!file.exists()) return 0
        val restored = runCatching { rulesFromJson(file.readText()) }.getOrDefault(emptyList())
        if (restored.isEmpty()) {
            file.delete()
            return 0
        }
        val result = importRules(restored)
        file.delete()
        return result.added + result.updated
    }

    /**
     * 批量导入：增量合并。同一条规则（同 id，或「名称 + 目标包名 + 匹配正则」）有变化就覆盖，
     * 本地已有且完全一样的原样留着（计入 unchanged），其余追加。本地其它规则一律不动，也不删。
     */
    fun importRules(imported: List<RuleConfig>): RuleImportResult {
        if (imported.isEmpty()) return RuleImportResult(added = 0, updated = 0)
        val merged = readRules().toMutableList()
        var added = 0
        var updated = 0
        var unchanged = 0
        for (rule in imported) {
            val index = RuleTransfer.indexOfSameRule(merged, rule)
            when {
                index < 0 -> {
                    merged.add(rule)
                    added++
                }
                merged[index] == rule -> unchanged++
                else -> {
                    merged[index] = rule
                    updated++
                }
            }
        }
        if (added == 0 && updated == 0) {
            return RuleImportResult(added = 0, updated = 0, unchanged = unchanged)
        }
        persistRules(merged)
        // 云端规则包里没有分组信息，导入后按名称/包名补一轮
        autoAssignGroups { DefaultRuleGroups.inferGroupKey(it) }
        return RuleImportResult(added = added, updated = updated, unchanged = unchanged)
    }

    /**
     * 把 groupKey 指向不存在的分组的规则重新归类。
     *
     * 只在整包导入后用：v3 之前的备份不带分组段，导进来的规则会挂着几十个空的 groupKey，
     * 界面上看着像「未分组」，但改分组、按组替换目标这些操作都按 groupKey 精确匹配，
     * 悬空引用会让它们全部落空。这里按现有分组表重判一次，重判结果写回磁盘。
     *
     * 返回改动的条数，0 表示本来就是干净的。
     */
    fun realignGroupKeys(knownGroupIds: Set<String>): Int {
        if (knownGroupIds.isEmpty()) return 0
        val rules = readRules()
        var changed = 0
        val realigned = rules.map { rule ->
            val key = rule.groupKey
            if (key.isNullOrBlank() || key in knownGroupIds) {
                rule
            } else {
                changed++
                rule.copy(groupKey = DefaultRuleGroups.inferGroupKey(rule))
            }
        }
        if (changed > 0) persistRules(realigned)
        return changed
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
        // 先建 id → rule 索引：原来每取一条都 firstOrNull 线性扫一遍，整轮是 O(n²)
        val byId = categoryRules.associateBy { it.id }
        val orderedIds = orderedRuleIds.toSet()
        val orderedRules = orderedRuleIds.mapNotNull { byId[it] } +
            categoryRules.filterNot { it.id in orderedIds }
        val categoryIterator = orderedRules.iterator()
        val rules = currentRules.map { rule ->
            if (rule.category in categories && categoryIterator.hasNext()) categoryIterator.next() else rule
        }
        // 拖动改的是数组顺序，层号得跟着重排，否则下次启动按旧 priority 一归位，用户白拖
        persistCompacted(rules)
    }

    /**
     * 把网盘类各平台组合并成一条统一优先级链：
     * 第一层「云取」这类聚合解析 App → 第二层各官方网盘 App → 第三层浏览器兜底。
     * 合并后组内顺序与原来的「组内退让」等价，只是从「每个 App 一条链」变成「整个网盘类一条链」。
     */
    fun mergeNetdiskChain(): Boolean {
        val current = readRules()
        val merged = mergeNetdiskChainIn(current)
        if (merged == current) return false
        persistRules(merged)
        return true
    }

    /** [mergeNetdiskChain] 的纯函数版本：没变化就把原列表原样返回，调用方靠 equals 判断。 */
    private fun mergeNetdiskChainIn(current: List<RuleConfig>): List<RuleConfig> {
        val chainId = DefaultRuleGroups.NETDISK_CHAIN
        val inside = current.filter { it.groupKey == chainId }
        val legacy = current.filter { it.groupKey?.startsWith("netdisk.") == true }
        if (legacy.isEmpty()) return current

        fun tierOf(rule: RuleConfig): Int = when {
            DefaultRuleGroups.isCloudFetchRule(rule) -> 1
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
        return rest
    }

    /**
     * 按内置层级（[DefaultRuleGroups.inferTier]）把每组规则的层号落盘并按层排序：
     * 网盘链 = 云取 → 官方网盘 → 浏览器；B站 = PiliPlus → 官方 → 国际版；抖音 = 抖音 → 极速版；
     * 磁力/电驴 = 115 → 云取 → 迅雷。
     * 手点过 priority 的规则保留自己的层，不会被覆盖；导入后 priority 归零的规则也能立刻补回层号。
     * 只由导入合并和启动归一调用，没有独立入口 —— 原来那个 public 包装没人用，删掉免得又跑出第二条真源。
     */
    private fun applyPackageOrderingIn(current: List<RuleConfig>): List<RuleConfig> {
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
    private fun compactPriorities(rules: List<RuleConfig>, groupKeys: List<String>): List<RuleConfig> {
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

    /** 按当前数组顺序压实层号并落盘；没变化不写文件。 */
    private fun persistCompacted(rules: List<RuleConfig>) {
        persistRules(compactPriorities(rules, rules.mapNotNull { it.groupKey }.distinct()))
    }

    /**
     * 启动时的一次性归一：下线规则回收 → 补分组 → 网盘链合并 → 分层归位。
     *
     * 以前在规则页里分四次调用，每次都要读一遍规则、必要时各落一次盘；
     * 合并成一次内存流水线后，无论中间做了几步，最多只写一次文件。
     */
    fun normalizeBuiltinRules(inferGroup: (RuleConfig) -> String): Boolean {
        val current = readRules()
        if (current.isEmpty()) return false
        val retired = if (current.any { it.id in LEGACY_RULE_IDS }) {
            current.filterNot { it.id in LEGACY_RULE_IDS }
        } else {
            current
        }
        val grouped = retired.map { rule ->
            if (rule.groupKey.isNullOrBlank()) rule.copy(groupKey = inferGroup(rule)) else rule
        }
        val merged = mergeNetdiskChainIn(grouped)
        val ordered = applyPackageOrderingIn(merged)
        if (ordered == current) return false
        persistRules(ordered)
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
        persistCompacted(mutable)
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
        persistCompacted(mutable)
        return variant
    }

    /**
     * 落盘改成异步：调用方（多半是 UI 线程）只做一次序列化 + 更新内存缓存就返回，
     * 写文件、同步 hook 触发索引、发变更事件都放到单线程 IO 队列里按顺序做。
     *
     * 顺序很关键：内存里先把新规则当成权威值（[pendingWrites] 计数保证期间的 readRules 不会再读旧文件），
     * 写完再用真实 mtime/长度复位缓存，这样「读一次刚保存的规则」永远是新的，也不会重复解析。
     * IO 线程是非 daemon 的，进程退出前会把队列里的写盘做完，不会丢最后几笔改动。
     */
    fun persistRules(rules: List<RuleConfig>) {
        val snapshot = rules.toList()
        val json = rulesToJson(snapshot)
        pendingWrites.incrementAndGet()
        cachedRules = RulesCache(-1L, -1L, snapshot)
        statCache = StatCache(System.currentTimeMillis(), snapshot)
        ioExecutor.execute {
            try {
                val file = rulesFile()
                file.writeText(json)
                cachedRules = RulesCache(file.lastModified(), file.length(), snapshot)
                statCache = StatCache(System.currentTimeMillis(), snapshot)
            } catch (throwable: Throwable) {
                HyperLog.d("RuleRepository", "write rules failed", throwable)
            } finally {
                pendingWrites.decrementAndGet()
            }
            // 规则变了就顺手把 hook 侧的触发索引刷新一遍
            TriggerIndexSync.sync(context)
            ruleChanges.tryEmit(Unit)
        }
    }

    private fun rulesFile() = context.filesDir.resolve(RULES_FILE_NAME)

    /** 清空前的快照：只留最近一份，恢复一次就删掉。 */
    private fun snapshotFile() = context.filesDir.resolve(CLEAR_SNAPSHOT_FILE_NAME)

    private data class RulesCache(
        val modified: Long,
        val length: Long,
        val rules: List<RuleConfig>,
    )

    /** 上一次 stat 的结果 + 时间戳，用来在同一个事件里复用读取结果。 */
    private data class StatCache(
        val at: Long,
        val rules: List<RuleConfig>,
    )

    companion object {
        private val ruleChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val changes = ruleChanges.asSharedFlow()

        /** 单线程顺序写，多条规则改动不会互相踩 */
        private val ioExecutor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "HyperCopyRuleIo")
        }

        /** 还在排队/执行中的写盘任务数，>0 时内存缓存就是权威值 */
        private val pendingWrites = AtomicInteger(0)

        /** 同一事件里重复读规则的复用窗口：够短，用户改完规则立刻能读到新值。 */
        private const val STAT_CACHE_TTL_MILLIS = 500L

        @Volatile
        private var cachedRules: RulesCache? = null

        const val RULES_FILE_NAME = "rules.json"

        /** 清空/清理已停用之前的整库快照，只在 filesDir 里，不进备份包。 */
        const val CLEAR_SNAPSHOT_FILE_NAME = "rules_before_clear.json"
    }
}
