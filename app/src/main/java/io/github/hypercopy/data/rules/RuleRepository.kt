package io.github.hypercopy.data.rules

import io.github.hypercopy.R
import io.github.hypercopy.data.AtomicWrite
import io.github.hypercopy.data.writeOk

import android.content.Context
import io.github.hypercopy.HyperLog
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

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
        val generation = cacheGeneration.get()
        statCache?.let { hit ->
            if (statCacheReusable(hit.at, hit.generation, generation, now)) return hit.rules
        }
        val file = rulesFile()
        if (!file.exists()) {
            statCache = StatCache(now, emptyList(), generation)
            return emptyList()
        }
        val modified = file.lastModified()
        val length = file.length()
        // 进程内缓存：同一份文件反复读取（一次复制会读 2~3 次）不再重复压盘+解析
        cached?.let { snapshot ->
            if (snapshot.modified == modified && snapshot.length == length) {
                statCache = StatCache(now, snapshot.rules, generation)
                return snapshot.rules
            }
        }
        // 主文件半截时退回 .bak：读到坏 JSON 就当空列表，下一次改动会把空列表写回去，整库就真没了
        val rules = AtomicWrite.read(file) { text -> runCatching { rulesFromJson(text) }.getOrNull() }
            .orEmpty()
        cachedRules = RulesCache(modified, length, rules)
        statCache = StatCache(now, rules, generation)
        return rules
    }

    fun saveRule(rule: RuleConfig) = mutating(
        label = { context.getString(R.string.undo_label_save, rule.name) },
    ) {
        saveRuleInternal(rule)
    }

    private fun saveRuleInternal(rule: RuleConfig) {
        // 新规则没有分组时按名称/包名自动归组，省得手动拖
        val grouped = if (rule.groupKey.isNullOrBlank()) {
            rule.copy(groupKey = inferredGroupKey(rule))
        } else {
            rule
        }
        // 记一下内容变更时间，规则包做版本对比时靠它判断哪条改过
        val normalized = grouped.copy(updatedAt = System.currentTimeMillis())
        val currentRules = readRules()
        val rules = if (currentRules.any { it.id == normalized.id }) {
            currentRules.map { if (it.id == normalized.id) normalized else it }
        } else {
            insertIntoGroup(currentRules, normalized)
        }
        // 层号跟着数组顺序压实：新规则没写过层号(0)，压完就跟它所在那一层并列，
        // 界面上标的「第几优先级」和实际第一个跳谁才是同一回事
        persistRules(compactPriorities(rules, rules.mapNotNull { it.groupKey }.distinct()))
    }

    fun setRuleEnabled(ruleId: String, enabled: Boolean) = mutating(
        label = { context.getString(R.string.undo_label_toggle) },
    ) {
        setRuleEnabledInternal(ruleId, enabled)
    }

    private fun setRuleEnabledInternal(ruleId: String, enabled: Boolean) {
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
    fun mergeRule(rule: RuleConfig): Boolean = mutating(
        label = { context.getString(R.string.undo_label_merge, rule.name) },
    ) {
        mergeRuleInternal(rule)
    }

    private fun mergeRuleInternal(rule: RuleConfig): Boolean {
        val grouped = if (rule.groupKey.isNullOrBlank()) {
            rule.copy(groupKey = inferredGroupKey(rule))
        } else {
            rule
        }
        val normalized = grouped.copy(updatedAt = System.currentTimeMillis())
        val current = readRules().toMutableList()
        val index = RuleTransfer.indexOfSameRule(current, normalized)
        val rules = if (index >= 0) {
            // 云端下发同样只更新内容，不把用户手动关掉的规则重新打开
            val next = RuleTransfer.keepLocalEnabled(normalized, current[index])
            // 比内容时要把刚刷新的 updatedAt 排掉：不排掉这一档永远走不到，
            // 云端重复下载一条已装过的规则会一直报「已添加」
            if (RuleTransfer.sameContent(next, current[index])) return false
            current[index] = next
            current
        } else {
            // 云端规则同样要落进它自己那一组，别一路追加到整库末尾
            insertIntoGroup(current, normalized).toMutableList()
        }
        persistRules(compactPriorities(rules, rules.mapNotNull { it.groupKey }.distinct()))
        return true
    }

    /** 整包备份恢复用：用备份里的规则整体替换本地规则，语义是「回到备份那一刻」。 */
    fun replaceAll(rules: List<RuleConfig>): Int = mutating(
        label = { context.getString(R.string.undo_label_restore_backup) },
    ) {
        replaceAllInternal(rules)
    }

    private fun replaceAllInternal(rules: List<RuleConfig>): Int {
        val removed = (readRules().map { it.id }.toSet() - rules.map { it.id }.toSet()).size
        persistRules(rules)
        assignMissingGroups()
        // 备份里没有的规则等于被删掉了，计数表跟着收一遍
        RuleUsageStore.retainOnly(context, rules.map { it.id }.toSet())
        return removed
    }

    /**
     * 批量启用 / 停用。只落一次盘，别在循环里调 [setRuleEnabled]。
     *
     * @return 实际改动的条数，全是同一个状态时返回 0，调用方也没什么可提示的。
     */
    fun setRulesEnabled(ruleIds: Set<String>, enabled: Boolean): Int = mutating(
        label = { context.getString(R.string.undo_label_batch) },
    ) {
        setRulesEnabledInternal(ruleIds, enabled)
    }

    private fun setRulesEnabledInternal(ruleIds: Set<String>, enabled: Boolean): Int {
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

    fun deleteRules(ruleIds: Set<String>) = mutating(
        label = { context.getString(R.string.undo_label_delete) },
    ) {
        deleteRulesInternal(ruleIds)
    }

    private fun deleteRulesInternal(ruleIds: Set<String>) {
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
            AtomicWrite.write(snapshotFile(), rulesToJson(current))
        }.writeOk()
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
        return AtomicWrite.read(file) { text -> runCatching { rulesFromJson(text) }.getOrNull() }?.size ?: 0
    }

    /**
     * 把快照里的规则合并回来（增量，不覆盖现在的规则），成功后删掉快照，避免重复恢复。
     *
     * @return 恢复的条数，0 表示快照不存在或已经一样了。
     */
    fun restoreClearSnapshot(): Int {
        val file = snapshotFile()
        if (!file.exists()) return 0
        val restored = AtomicWrite.read(file) { text -> runCatching { rulesFromJson(text) }.getOrNull() }
            .orEmpty()
        if (restored.isEmpty()) {
            AtomicWrite.delete(file)
            return 0
        }
        // 快照是「清空那一刻」的样子，分组表是「现在」的样子：中间删过的组，规则上还挂着它的 key。
        // 直接合回去就是一批悬空引用（界面看着像未分组，按组改目标/排序全匹配不上，组被人重新建出来
        // 这些规则还会自己跳回去），所以先按当前分组表洗一遍再入库。
        val groups = runCatching { RuleGroupRepository(context).read().groups }.getOrDefault(emptyList())
        val result = importRules(realignGroupKeysOf(restored, groups))
        // 连 .bak 一起删，否则「有没有可恢复的快照」会一直读到备份，恢复入口挂在那儿关不掉
        AtomicWrite.delete(file)
        return result.added + result.updated
    }

    /**
     * 批量导入：增量合并。同一条规则（同 id，或「名称 + 目标包名 + 匹配正则」）有变化就覆盖，
     * 本地已有且完全一样的原样留着（计入 unchanged），其余追加。本地其它规则一律不动，也不删。
     */
    fun importRules(imported: List<RuleConfig>): RuleImportResult = mutating(
        label = { context.getString(R.string.undo_label_import) },
    ) {
        importRulesInternal(imported)
    }

    private fun importRulesInternal(imported: List<RuleConfig>): RuleImportResult {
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
                else -> {
                    // 内容按新的一份更新，但开关沿用本地：用户手动关掉的规则不该被导入悄悄打开
                    val next = RuleTransfer.keepLocalEnabled(rule, merged[index])
                    if (next == merged[index]) {
                        unchanged++
                    } else {
                        merged[index] = next
                        updated++
                    }
                }
            }
        }
        if (added == 0 && updated == 0) {
            return RuleImportResult(added = 0, updated = 0, unchanged = unchanged)
        }
        persistRules(merged)
        // 云端规则包里没有分组信息，导入后按名称/包名补一轮
        assignMissingGroups()
        return RuleImportResult(added = added, updated = updated, unchanged = unchanged)
    }

    /**
     * 删分组之后收尾：把组内规则的 `groupKey` 清掉，让「移到『其他』」这件事在数据上也成立。
     *
     * 不清理的话这些规则仍挂着指向已删分组的 key，分组一旦被重建（恢复备份/重新导入分组表），
     * 它们会自己跳回去。返回被清掉的条数。
     */
    fun detachGroup(groupId: String): Int = mutating(
        label = { context.getString(R.string.undo_label_detach_group) },
    ) {
        detachGroupInternal(groupId)
    }

    private fun detachGroupInternal(groupId: String): Int {
        if (groupId.isBlank()) return 0
        val rules = readRules()
        val detached = detachGroupKey(rules, groupId)
        val changed = rules.count { it.groupKey == groupId }
        if (changed > 0) persistRules(detached)
        return changed
    }

    /**
     * 把 groupKey 指向不存在的分组的规则重新归类。
     *
     * 只在整包导入后用：v3 之前的备份不带分组段，导进来的规则会挂着几十个空的 groupKey，
     * 界面上看着像「未分组」，但改分组、按组替换目标这些操作都按 groupKey 精确匹配，
     * 悬空引用会让它们全部落空。这里按现有分组表重判一次，重判结果写回磁盘。
     *
     * 重判的结果一定落在已知分组里（见 [realignGroupKey]）：推断出来的组不在本地表里
     * （用户删过这个组）时宁可留空，也不留一条新的悬空引用——那正是「删掉的组日后重建、
     * 规则自己跳回去」的成因。
     *
     * 返回改动的条数，0 表示本来就是干净的。
     */
    fun realignGroupKeys(groups: List<RuleGroupDef>): Int {
        if (groups.isEmpty()) return 0
        val rules = readRules()
        val realigned = realignGroupKeysOf(rules, groups)
        if (realigned === rules) return 0
        persistRules(realigned)
        return rules.indices.count { rules[it] != realigned[it] }
    }

    /**
     * 自动归组用的分组键：只认**当前这分**分组表。
     *
     * [DefaultRuleGroups.inferGroupKey] 只认内置表，吐出来的是内置 id。用户删过某个内置组之后
     * （删除不限内置，UI 也允许），照它写回去就是一条指向不存在分组的悬空 key：界面上照样显示
     * 「未分组」，可按组改目标、按组排序全是精确匹配，一条都命中不了；那个组日后一旦被重建，
     * 这些规则还会自己跳回去。这里统一走 [realignGroupKey]：组还在就用、删了又建过同名组就按名字认、
     * 都没有就不挂（留空）。
     */
    private fun inferredGroupKey(rule: RuleConfig): String? = realignGroupKey(rule, currentGroups())

    /** 当前分组表；读不出来就当没有表（这一轮不补分组，总比写一条悬空 key 强）。 */
    private fun currentGroups(): List<RuleGroupDef> =
        runCatching { RuleGroupRepository(context).read().groups }.getOrDefault(emptyList())

    /** 批量补空分组：分组表只读一次，规则多时不用一条读一遍盘。 */
    private fun assignMissingGroups() {
        val groups = currentGroups()
        autoAssignGroups { realignGroupKey(it, groups) }
    }

    /**
     * 批量替换目标应用：把选中规则的 packageName 一次换掉，模板与正则原样保留。
     * 换 B 站/网盘这类有多条规则的平台时不用逐条改。
     */
    fun replaceTargetPackage(ruleIds: Set<String>, packageName: String): Int = mutating(
        label = { context.getString(R.string.undo_label_target) },
    ) {
        replaceTargetPackageInternal(ruleIds, packageName)
    }

    private fun replaceTargetPackageInternal(ruleIds: Set<String>, packageName: String): Int {
        if (ruleIds.isEmpty()) return 0
        var changed = 0
        val rules = readRules().map { rule ->
            // 比的是整个目标而不是只比包名：包名早就一样、但还钉着别的 App 的界面时，
            // 这条也得改一次，否则「换应用」对它是永远不生效的死账
            val next = if (rule.id in ruleIds) rule.target.forPackage(packageName) else rule.target
            if (next != rule.target) {
                changed++
                rule.copy(target = next)
            } else {
                rule
            }
        }
        if (changed > 0) persistRules(rules)
        return changed
    }

    /**
     * 给还没分组的规则补上分组，返回是否有改动。
     *
     * [infer] 允许返回 `null`（推断出来的组不在当前分组表里）：那就留空，不给库里添一条悬空引用。
     */
    fun autoAssignGroups(infer: (RuleConfig) -> String?): Boolean {
        val rules = readRules()
        var changed = false
        val updated = rules.map { rule ->
            if (rule.groupKey.isNullOrBlank()) {
                val key = infer(rule)
                if (key.isNullOrBlank()) {
                    rule
                } else {
                    changed = true
                    rule.copy(groupKey = key)
                }
            } else {
                rule
            }
        }
        if (changed) persistRules(updated)
        return changed
    }

    /** 把规则挪到某个分组，返回真正改到的条数（已经在该组的不算）。 */
    fun assignGroup(ruleIds: Set<String>, groupKey: String): Int = mutating(
        label = { context.getString(R.string.undo_label_group) },
    ) {
        assignGroupInternal(ruleIds, groupKey)
    }

    private fun assignGroupInternal(ruleIds: Set<String>, groupKey: String): Int {
        if (ruleIds.isEmpty()) return 0
        var changed = 0
        val rules = readRules().map { rule ->
            if (rule.id in ruleIds && rule.groupKey != groupKey) {
                changed++
                rule.copy(groupKey = groupKey)
            } else {
                rule
            }
        }
        if (changed > 0) persistRules(rules)
        return changed
    }

    fun reorderRules(categories: Set<RuleCategory>, orderedRuleIds: List<String>) = mutating(
        label = { context.getString(R.string.undo_label_order) },
    ) {
        reorderRulesInternal(categories, orderedRuleIds)
    }

    private fun reorderRulesInternal(categories: Set<RuleCategory>, orderedRuleIds: List<String>) {
        if (categories.isEmpty() || orderedRuleIds.isEmpty()) return
        val currentRules = readRules()
        val rules = applyCategoryOrder(currentRules, categories, orderedRuleIds)
        // 顺序没变：拖了一下又放回原处、或者长按没拖动，不必写盘也不必重建触发索引
        if (rules === currentRules) return
        // 拖动改的是数组顺序，层号得跟着重排，否则下次启动按旧 priority 一归位，用户白拖
        persistCompacted(rules)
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
    fun normalizeBuiltinRules(): Boolean {
        val current = readRules()
        if (current.isEmpty()) return false
        val retired = if (current.any { it.id in LEGACY_RULE_IDS }) {
            current.filterNot { it.id in LEGACY_RULE_IDS }
        } else {
            current
        }
        val groups = currentGroups()
        val grouped = retired.map { rule ->
            if (rule.groupKey.isNullOrBlank()) rule.copy(groupKey = realignGroupKey(rule, groups)) else rule
        }
        val merged = mergeNetdiskChain(grouped)
        val ordered = applyPackageOrdering(merged)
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
            // 补的是「另一个 App 的同款直达」，源规则若钉着原 App 的某一页，那个组件对新 App 无效
            target = source.target.forPackage(packageName),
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
     * 记一次撤销点。
     *
     * 只在「真的改了东西」时记录：拿改动前后的整库比一次，没变就什么都不留。这样调用方
     * 不必自己判断「这次点下去到底写没写盘」（比如启用一条本来就启用的规则），也不会出现
     * 「点了撤回却发现规则没变」。
     *
     * 放在 [readRules] 前后各读一次，是因为 [persistRules] 用内存快照顶替磁盘：写完之后
     * 立刻 readRules 拿到的是新内容，比较才有意义。
     */
    private inline fun <T> mutating(label: () -> String, block: () -> T): T {
        val before = readRules()
        val result = block()
        if (readRules() != before) {
            runCatching { undoStore.record(before, label()) }
                .onFailure { HyperLog.d("RuleRepository", "record undo failed", it) }
        }
        return result
    }

    /** 有没有可撤回的改动；返回说明文字（如「删除 3 条规则」），没有就 null。要读文件，别在主线程调。 */
    fun undoAvailable(): String? = undoStore.peek()?.label?.takeIf { it.isNotBlank() }

    /**
     * 撤回上一次修改：把整库写回改动前的快照，撤销点随即删除（只留一层，不连环撤）。
     *
     * 不用「反过来做一遍」是有原因的：删除、批量改目标、拖顺序、导入各有各的反向逻辑，
     * 写十份不如存一份整库。代价是撤回会覆盖这期间别处加进来的规则——但撤回本身就是
     * 「回到那之前」，这与用户的预期一致。
     *
     * @return 撤回后的规则条数，0 表示没有撤销点。
     */
    fun undoLastChange(): Int {
        val snapshot = undoStore.take() ?: return 0
        persistRules(snapshot.rules)
        // 撤回来的规则不该还挂在「已删除」名册里，否则云端会继续显示成「你删过这条」
        RuleUsageStore.retainOnly(context, snapshot.rules.map { it.id }.toSet())
        return snapshot.rules.size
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
        // 换代：别的实例手里的 statCache 立刻作废，否则它 500ms 内的读还会拿到改之前的规则
        val generation = cacheGeneration.incrementAndGet()
        pendingWrites.incrementAndGet()
        cachedRules = RulesCache(-1L, -1L, snapshot)
        statCache = StatCache(System.currentTimeMillis(), snapshot, generation)
        ioExecutor.execute {
            try {
                val file = rulesFile()
                if (AtomicWrite.write(file, json)) {
                    // 期间又排了一笔更新的写入时，内存以更新的那份为准，别拿这一笔的旧快照盖回去
                    if (generation == cacheGeneration.get()) {
                        cachedRules = RulesCache(file.lastModified(), file.length(), snapshot)
                        statCache = StatCache(System.currentTimeMillis(), snapshot, generation)
                    }
                } else {
                    // 写不进去就别装作存好了：缓存放空，下次读盘如实反映磁盘上的旧内容。
                    // 以前这里不看 write 的返回值，缓存被钉在「新快照 + 旧 mtime」上，界面上一直
                    // 显示改成功，直到进程重启才变回原样——比当场失败更让人摸不着头脑。
                    if (generation == cacheGeneration.get()) {
                        cachedRules = null
                        statCache = null
                    }
                    HyperLog.d("RuleRepository", "write rules failed: AtomicWrite returned false")
                }
            } catch (throwable: Throwable) {
                if (generation == cacheGeneration.get()) {
                    cachedRules = null
                    statCache = null
                }
                HyperLog.d("RuleRepository", "write rules failed", throwable)
            } finally {
                pendingWrites.decrementAndGet()
            }
            // 规则变了就顺手把 hook 侧的触发索引刷新一遍
            TriggerIndexSync.sync(context)
            ruleChanges.tryEmit(Unit)
        }
    }

    private val undoStore by lazy {
        RuleUndoStore(context.filesDir.resolve(RuleUndoStore.FILE_NAME))
    }

    private fun rulesFile() = context.filesDir.resolve(RULES_FILE_NAME)

    /** 清空前的快照：只留最近一份，恢复一次就删掉。 */
    private fun snapshotFile() = context.filesDir.resolve(CLEAR_SNAPSHOT_FILE_NAME)

    private data class RulesCache(
        val modified: Long,
        val length: Long,
        val rules: List<RuleConfig>,
    )

    /** 上一次 stat 的结果 + 时间戳 + 当时的写盘代，用来在同一个事件里复用读取结果。 */
    private data class StatCache(
        val at: Long,
        val rules: List<RuleConfig>,
        val generation: Int,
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

        /**
         * 写盘代：每次 [persistRules] 自增一次。
         *
         * `statCache` 是实例字段（一次复制会连着读 2~3 次，500ms 内复用结果），但写盘可能发生在
         * 另一个实例上——剪贴板那边常驻一个仓库，设置页又是另一个。没有这道代次的话，别的实例
         * 刚改完规则，本实例 500ms 内的读还会命中旧 stat 结果：用户刚关掉的规则还能跳一次。
         */
        private val cacheGeneration = AtomicInteger(0)

        /** 同一事件里重复读规则的复用窗口：够短，用户改完规则立刻能读到新值。 */
        internal const val STAT_CACHE_TTL_MILLIS = 500L

        @Volatile
        private var cachedRules: RulesCache? = null

        const val RULES_FILE_NAME = "rules.json"

        /** 清空/清理已停用之前的整库快照，只在 filesDir 里，不进备份包。 */
        const val CLEAR_SNAPSHOT_FILE_NAME = "rules_before_clear.json"
    }
}

/**
 * 这份 stat 结果还能不能复用。
 *
 * 两道闸：还在复用窗口内（同一事件里连着读几次），且期间没有别的实例落过盘（写盘代没变）。
 * 只看时间的话，A 实例写完、B 实例 500ms 内读，B 会拿到 A 写之前的规则。
 */
internal fun statCacheReusable(
    cachedAt: Long,
    cachedGeneration: Int,
    currentGeneration: Int,
    now: Long,
    ttlMillis: Long = RuleRepository.STAT_CACHE_TTL_MILLIS,
): Boolean = cachedGeneration == currentGeneration && now - cachedAt < ttlMillis
