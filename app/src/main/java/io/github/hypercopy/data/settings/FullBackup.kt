package io.github.hypercopy.data.settings

import android.content.Context
import io.github.hypercopy.Config
import io.github.hypercopy.data.FileStamp
import io.github.hypercopy.data.block.SmsBlockRepository
import io.github.hypercopy.data.events.EventLogRepository
import io.github.hypercopy.data.history.JumpHistoryRepository
import io.github.hypercopy.data.mail.MailHintStore
import io.github.hypercopy.data.rules.CloudIgnoreStore
import io.github.hypercopy.data.rules.CloudVersionStore
import io.github.hypercopy.data.rules.RuleGroupRepository
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.SmsPackStore
import io.github.hypercopy.data.rules.rulesFromJson
import io.github.hypercopy.data.rules.rulesToJson
import org.json.JSONArray
import org.json.JSONObject

/**
 * 换机迁移用的整包备份：设置 + 规则 + 分组一次带走。
 *
 * 之前是两套独立的能力——设置页导出 prefs，规则页导出 rules.json，换台手机要点两次、
 * 存两个文件。这里把三者塞进同一个 JSON，导入时按段处理，缺哪段就跳过哪段。
 *
 * 分组单独成段是因为它存在 `rule_groups.json` 里，不在 prefs 也不在规则数组里：
 * v2 的备份只带了 prefs 和 rules，导入后规则的 groupKey 找不到组，全变成未分组。
 *
 * format 4 又补了两段同样不在 prefs 里的配置：`ignored`（用户删掉的云规则名册）和
 * `smsPacks`（哪些云端短信关键词包已经加过）。缺了前者的后果最明显——换机恢复后
 * 点一次「下载全部」，用户亲手删掉的云规则会全部自己长回来。
 *
 * format 5 补上最后三份「也不在 prefs 里」的数据：`block`（短信拦截的黑名单 / 白名单 /
 * 关键词规则）、`events`（记录页的全部历史）、`history`（跳转历史）。前三段都在各自的
 * filesDir 文件里，前两版备份都没带——换机之后拦截是空的、记录页和统计也是空的。
 *
 * format 6 再补一段 `mailHints`（邮箱标题判据的三组词）。它同样是 filesDir 里的独立文件，
 * 而且是用户能逐条删改的配置：不进备份的话，换机后回到内置词表，用户自己攒的词全丢。
 *
 * format 7 补上最后一份还在 filesDir 里的配置：`cloudVersions`（每条云规则装到的是哪一版）。
 * 它是「已装 / 有新版本」判断的唯一依据，不进备份的话换机后每条云规则都回到「没装过」，
 * 用户明明备份里带着版本信息，却得自己一条条对。
 *
 * 格式：
 * ```
 * { "app": ..., "format": 7, "exportedAt": ..., "prefs": {...}, "rules": [...],
 *   "groups": {...}, "ignored": {...}, "smsPacks": {...},
 *   "block": {...}, "events": [...], "history": [...], "mailHints": {...},
 *   "cloudVersions": {...} }
 * ```
 */
object FullBackup {
    const val FORMAT_VERSION = 7
    const val MIME_TYPE = "application/json"

    /** 内层 prefs 文档自己的格式号，和整包格式分开走，两者版本不联动。 */
    const val PREFS_FORMAT_VERSION = 1

    /** [ImportResult.prefsApplied] 的两个失败值，区分「这不是本 App 的备份」和「备份比当前版本新」。 */
    const val REJECT_NOT_BACKUP = -1
    const val REJECT_TOO_NEW = -2

    /**
     * 文件认不认得出来。
     *
     * 以前只做 `JSONObject(text)` 就开导，随便一个 JSON 都能走到「已恢复 0 项设置」，
     * 拿别的 App 的备份进来看着像成功、实际什么都没发生。现在按 `app` / `format`
     * 两个字段先判一次，认不出来就不让用户点确认。
     */
    enum class Verdict { OK, NOT_BACKUP, TOO_NEW }

    /** 一个文件可能是整包备份，也可能只是规则包；导入入口不再让用户先选类型。 */
    enum class ImportKind { BACKUP, RULES, UNKNOWN }

    /**
     * 认文件类型：先按整包备份判一次，认不出来再看里面有没有 rules 数组。
     *
     * 规则包是「只含 rules」的 JSON（导出中心那一份），它没有 app/format，走原来的备份判定
     * 只会得到「这不是 HyperCopy 的备份文件」——用户手上两三种文件长得一样，不该让他自己分。
     */
    fun detect(text: String): ImportKind {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return ImportKind.UNKNOWN
        val root = runCatching { JSONObject(trimmed) }.getOrNull()
        if (root != null && verdictOf(root) != Verdict.NOT_BACKUP) return ImportKind.BACKUP
        val rulesInFile = root?.optJSONArray("rules")?.length()
            ?: runCatching { JSONArray(trimmed).length() }.getOrDefault(0)
        return if (rulesInFile > 0) ImportKind.RULES else ImportKind.UNKNOWN
    }

    /**
     * @param groupsRestored 分组配置有没有一起恢复。v3 之前的备份没有这一段，
     *   规则里的 `groupKey` 会指向不存在的组，得让用户知道需要重新分组。
     * @param ignoredRestored 恢复进名册的「删过的云规则」条数；备份没这一段时是 0。
     * @param smsPacksRestored 恢复的「已加入的短信关键词包」份数；备份没这一段时是 0。
     */
    data class ImportResult(
        val prefsApplied: Int,
        val rulesWritten: Int,
        val rulesRemoved: Int = 0,
        val groupsRestored: Boolean = false,
        /** 覆盖前有没有存下「导入前的规则」快照，存了就能在规则页恢复回来。 */
        val snapshotSaved: Boolean = false,
        val ignoredRestored: Int = 0,
        val smsPacksRestored: Int = 0,
        /** 拦截配置有没有恢复成功；备份里没这一段时是 false。 */
        val blockRestored: Boolean = false,
        /** 恢复进本地的记录条数；备份没这一段时是 0。 */
        val eventsRestored: Int = 0,
        /** 恢复进本地的跳转历史条数；备份没这一段时是 0。 */
        val historyRestored: Int = 0,
        /** 恢复进本地的邮箱词表词数；备份没这一段时是 0。 */
        val mailHintsRestored: Int = 0,
        /**
         * 备份里明明有内容、却一条都没恢复进来的段数（记录 / 跳转历史 / 邮箱词表 / 拦截配置 /
         * 删过的云规则 / 短信包）。以前这些段坏了也只是「恢复 0 条」，提示里照样写「已恢复」，
         * 用户换机之后才发现记录没了——这里让调用方至少能说一句。
         */
        val failedSections: Int = 0,
        /**
         * 备份里明明带着分组、却没恢复进来（解析失败或写盘失败）。
         *
         * 以前这种情况和「老备份没有分组段」共用一个 false，提示统一写「这份备份不含分组」——
         * 说的不是事实，用户也就想不到换一份备份重来，只会以为分组是自己弄丢的。
         */
        val groupsFailed: Boolean = false,
    ) {
        val total: Int get() = (if (prefsApplied > 0) prefsApplied else 0) + rulesWritten
    }

    /**
     * 导出的结果：正文 + 这一次没读出来的段名。
     *
     * [`export`] 里每一段都是 `runCatching{}.getOrNull()`，读不出来会把 null 换成空对象照写进
     * 文件——文件是完整的 JSON、导出也报成功，只是那一段的内容是空的。换机导入时才发现，
     * 那时候原机往往已经不在了，备份里没有就是没有。所以把失败的段名带出来，由调用方说一句。
     */
    data class ExportResult(val text: String, val missingSections: List<String>) {
        val complete: Boolean get() = missingSections.isEmpty()
    }

    fun defaultFileName(now: Long = System.currentTimeMillis()): String =
        FileStamp.fileName("hypercopy-backup", "json", now)

    /**
     * 导入前的账：备份里有什么、本地会被换成什么。
     *
     * 整包恢复是全量覆盖，点下去之前得让人知道「会写进去 120 条、删掉本地 8 条」，
     * 而不是导入完了看一个 toast 才知道被清了几条。文件认不出来时返回 null。
     */
    data class Preview(
        val rulesInBackup: Int,
        val localRules: Int,
        val groupsInBackup: Int,
        val prefsCount: Int,
        /** 备份里有没有 rules 段：老备份没有，导入时不动本地规则。 */
        val hasRules: Boolean,
        /**
         * 按 id 算出来会被删掉的条数。
         *
         * 不能用「本地条数 - 备份条数」估：从另一台手机导进来的备份条数常常一样，
         * 但 id 全不同，实际是全删全建，按差值算会显示「不会删任何规则」。
         */
        val rulesRemoved: Int = 0,
        /** 导出时间，0 表示备份里没写（v1/v2 的老文件）。 */
        val exportedAt: Long = 0L,
        val verdict: Verdict = Verdict.OK,
        /** 备份里的「删过的云规则」条数；-1 表示这一段缺失（format 3 及更早，导入时不动本地名册）。 */
        val ignoredInBackup: Int = -1,
        /** 备份里的「已加入的短信关键词包」份数；-1 表示这一段缺失。 */
        val smsPacksInBackup: Int = -1,
        /** 备份里有没有拦截配置这一段；-1 表示缺失（format 4 及更早）。 */
        val blockInBackup: Int = -1,
        /** 备份里的记录条数；-1 表示缺失。 */
        val eventsInBackup: Int = -1,
        /** 备份里的跳转历史条数；-1 表示缺失。 */
        val historyInBackup: Int = -1,
        /** 备份里的邮箱词表词条数；-1 表示缺失（format 5 及更早）。 */
        val mailHintsInBackup: Int = -1,
        /**
         * 导出时被脱敏跳过的凭据项数（导出中心的「包含授权码」关着时才会有）。
         *
         * 备份本身是完整的，只是这几项没写进来。不在确认框里说一句，用户导完会以为
         * 邮箱验证码也搬过来了，实际每台机都得重填一次授权码。
         */
        val redactedInBackup: Int = 0,
    )

    fun preview(context: Context, text: String): Preview? {
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return null
        val rulesArray = root.optJSONArray("rules")
        val groupArray = root.optJSONObject("groups")?.optJSONArray("groups")
        val localIds: Set<String> = runCatching { RuleRepository(context).readRules().map { it.id }.toSet() }
            .getOrDefault(emptySet<String>())
        val backupIds: Set<String> = rulesArray?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                array.optJSONObject(index)?.optString("id")?.takeIf { it.isNotBlank() }
            }.toSet()
        }.orEmpty()
        val removed = removedRuleCount(
            localIds = localIds,
            backupIds = backupIds,
            backupCount = rulesArray?.length() ?: 0,
            hasRules = rulesArray != null,
        )
        return Preview(
            rulesInBackup = rulesArray?.length() ?: 0,
            localRules = localIds.size,
            groupsInBackup = groupArray?.length() ?: 0,
            prefsCount = root.optJSONObject("prefs")?.length() ?: 0,
            hasRules = rulesArray != null,
            rulesRemoved = removed,
            exportedAt = root.optLong("exportedAt", 0L),
            verdict = verdictOf(root),
            ignoredInBackup = root.optJSONObject("ignored")?.length() ?: -1,
            smsPacksInBackup = root.optJSONObject("smsPacks")?.length() ?: -1,
            // block 是配置对象（enabled/rules/whitelist 三个键），length() 是顶层键个数，
            // 不是规则条数；确认框文案按「条规则」报，这里得取 rules 数组长度
            blockInBackup = root.optJSONObject("block")?.let { block ->
                block.optJSONArray("rules")?.length() ?: 0
            } ?: -1,
            eventsInBackup = root.optJSONArray("events")?.length() ?: -1,
            historyInBackup = root.optJSONArray("history")?.length() ?: -1,
            mailHintsInBackup = root.optJSONObject("mailHints")?.let { hints ->
                listOf("strong", "weak", "negative").sumOf { key -> hints.optJSONArray(key)?.length() ?: 0 }
            } ?: -1,
            redactedInBackup = root.optJSONArray("redacted")?.length() ?: 0,
        )
    }

    /**
     * 认文件。没有 `app` 字段的老文件只要格式号认得出、里面确实有 prefs/rules/groups 之一
     * 就放行——v3 之前手写的单段文件就是这么存的，不认会把老备份挡在外面。
     */
    private fun verdictOf(root: JSONObject): Verdict {
        val app = root.optString("app")
        if (app.isNotEmpty() && app != Config.APPLICATION_ID) return Verdict.NOT_BACKUP
        val format = root.optInt("format", 0)
        if (format <= 0) return Verdict.NOT_BACKUP
        if (format > FORMAT_VERSION) return Verdict.TOO_NEW
        val hasSection = root.has("prefs") || root.has("rules") || root.has("groups") ||
            root.has("ignored") || root.has("smsPacks") ||
            root.has("block") || root.has("events") || root.has("history") || root.has("mailHints") ||
            root.has("cloudVersions")
        return if (hasSection) Verdict.OK else Verdict.NOT_BACKUP
    }

    /**
     * @param includeSecrets 是否把授权码这类凭据写进备份。尽头是「换机即用」，
     *   所以默认 true——备份文件由用户自己选位置（系统文件选择器），脱敏只在用户
     *   主动关掉这个开关时生效。关掉后 `redacted` 会列出被跳过的键，导入后对应项是未配置状态。
     */
    fun export(context: Context, includeSecrets: Boolean = true): ExportResult {
        // 读失败不能悄悄换成空段：备份看起来导出来了，其实是缺料的
        val missing = mutableListOf<String>()
        fun <T> part(name: String, read: () -> T): T? =
            runCatching(read).getOrNull().also { if (it == null) missing += name }

        val settings = part("prefs") {
            JSONObject(SettingsRepository(context).exportSettings(includeSecrets))
        }
        val rules = part("rules") { JSONObject(rulesToJson(RuleRepository(context).readRules())) }
        val groups = part("groups") { JSONObject(RuleGroupRepository(context).exportText()) }
        val ignored = part("ignored") { CloudIgnoreStore(context).toJson() }
        val smsPacks = part("smsPacks") { SmsPackStore(context).toJson() }
        val block = part("block") { SmsBlockRepository(context).exportJson() }
        val events = part("events") { EventLogRepository.exportJson(context) }
        val history = part("history") { JumpHistoryRepository(context).exportJson() }
        val mailHints = part("mailHints") { MailHintStore(context).toJson() }
        val cloudVersions = part("cloudVersions") { CloudVersionStore(context).toJson() }
        val text = JSONObject()
            .put("app", Config.APPLICATION_ID)
            .put("format", FORMAT_VERSION)
            .put("exportedAt", System.currentTimeMillis())
            .put("prefs", settings?.optJSONObject("prefs") ?: JSONObject())
            .put("redacted", settings?.optJSONArray("redacted") ?: JSONArray())
            .put("rules", rules?.optJSONArray("rules") ?: JSONArray())
            .put("groups", groups ?: JSONObject())
            .put("ignored", ignored ?: JSONObject())
            .put("smsPacks", smsPacks ?: JSONObject())
            .put("block", block ?: JSONObject())
            .put("events", events ?: JSONArray())
            .put("history", history ?: JSONArray())
            .put("mailHints", mailHints ?: JSONObject())
            .put("cloudVersions", cloudVersions ?: JSONObject())
            .toString(2)
        return ExportResult(text, missing)
    }

    /**
     * 导入整包。返回实际写入的数量；文件根本认不出来时 [ImportResult.prefsApplied] 为 -1。
     *
     * 整包备份是「那一刻的快照」，所以恢复走 [RuleRepository.replaceAll]：以备份里的规则为准，
     * 本地多出来的（备份之后新建的）会被清掉，恢复完的状态和备份时一致。
     * 如果只是想往现有库里补几条，用规则页的导入规则包，那条路径是增量合并。
     */
    fun import(context: Context, text: String): ImportResult {
        val root = runCatching { JSONObject(text) }.getOrNull()
            ?: return ImportResult(prefsApplied = REJECT_NOT_BACKUP, rulesWritten = 0)

        // 和 preview 同一套判定：预检被绕过（比如直接喂文本）时这里也要挡住
        when (verdictOf(root)) {
            Verdict.NOT_BACKUP -> return ImportResult(prefsApplied = REJECT_NOT_BACKUP, rulesWritten = 0)
            Verdict.TOO_NEW -> return ImportResult(prefsApplied = REJECT_TOO_NEW, rulesWritten = 0)
            Verdict.OK -> Unit
        }

        val prefs = root.optJSONObject("prefs")
        val applied = if (prefs == null) {
            0
        } else {
            SettingsRepository(context).importSettings(
                JSONObject()
                    .put("app", Config.APPLICATION_ID)
                    .put("format", PREFS_FORMAT_VERSION)
                    .put("prefs", prefs)
                    .toString(),
            )
        }

        // 脱敏名单不是装饰：被跳过的凭据压根不在 prefs 里，而 importSettings 只覆盖出现过的键，
        // 不清掉的话目标机原来那份授权码会留着——界面显示「已填写」，用的却是上一个账号的凭据。
        val redactedNames = root.optJSONArray("redacted")?.let { array ->
            (0 until array.length()).mapNotNull { index ->
                array.optString(index).takeIf { key -> key.isNotBlank() }
            }
        }.orEmpty()
        if (redactedNames.isNotEmpty()) {
            runCatching { SettingsRepository(context).clearRedactedSecrets(redactedNames) }
        }

        // 分组要先于规则恢复：规则里的 groupKey 指向分组 id，组不在的话导入完全落成「未分组」
        val groupsRoot = root.optJSONObject("groups")
        val groupsInBackup = groupsRoot?.optJSONArray("groups")?.length() ?: 0
        val groupsRestored = groupsRoot != null &&
            runCatching { RuleGroupRepository(context).importText(groupsRoot.toString()) }.getOrDefault(false)
        // 段在、备份里确实有组、却没恢复进来：这一段是坏的，不是「备份没带分组」
        val groupsFailed = groupsSectionFailed(groupsRoot != null, groupsInBackup, groupsRestored)

        val rulesArray = root.optJSONArray("rules")
        val rules = if (rulesArray == null) {
            emptyList()
        } else {
            runCatching {
                rulesFromJson(JSONObject().put("rules", rulesArray).toString())
            }.getOrDefault(emptyList())
        }
        // 区分「没有规则段」（很老的备份，别动本地规则）和「规则段是空数组」（那一刻确实一条都没有，要清空）
        val hasRulesSection = rulesArray != null
        val written = if (hasRulesSection) rules.size else 0
        // 全量覆盖前先存一份当前规则的快照：「清空规则库」「清理已停用」「手选删除」都有这条退路，
        // 偏偏最危险的一步（整包覆盖）没有——导错文件就等于规则全没，还找不回来。
        // 快照落在规则页「更多 → 恢复上次清空」那个入口上，路径和清空之后完全一样。
        val snapshotSaved = if (hasRulesSection) {
            runCatching { RuleRepository(context).snapshotBeforeClear() }.getOrDefault(0) > 0
        } else {
            false
        }
        // replaceAll 顺手返回被清理掉的条数：备份之后新建、备份里没有的那些
        val removed = if (hasRulesSection) RuleRepository(context).replaceAll(rules) else 0

        // 分组段缺失时（v3 之前的备份），导进来的 groupKey 全是悬空的：界面上像未分组，
        // 但按组改目标、按组排序这些操作都是按 groupKey 精确匹配，悬空就一律失效。
        // 这里按当前分组表重判一次，让它们落到真实存在的组里。
        if (!groupsRestored) {
            runCatching {
                RuleRepository(context).realignGroupKeys(RuleGroupRepository(context).read().groups)
            }
        }

        // 「删过的云规则」名册和「已加入的短信包」账本都存在 filesDir，不在 prefs 里。
        // 段缺失（format 3 及更早）就一点都不动：老备份没这个信息，不代表本地这几个名册要清空。
        val ignoredRoot = root.optJSONObject("ignored")
        val ignoredRestored = ignoredRoot?.let {
            runCatching { CloudIgnoreStore(context).restore(it) }.getOrDefault(0)
        } ?: 0
        val packsRoot = root.optJSONObject("smsPacks")
        val smsPacksRestored = packsRoot?.let {
            runCatching { SmsPackStore(context).restore(it) }.getOrDefault(0)
        } ?: 0

        // 拦截配置、记录、跳转历史同理：段缺失（format 4 及更早）就一点都不动，
        // 老备份没这个信息，不代表本地这几份要清空
        val blockRoot = root.optJSONObject("block")
        val blockRestored = blockRoot?.let {
            runCatching { SmsBlockRepository(context).importJson(it) }.getOrDefault(false)
        } ?: false
        // block 是配置对象，length() 数的是顶层键（恒为 3），这里按规则 + 白名单条目数算「有内容」
        val blockInBackupCount = blockRoot?.let { b ->
            (b.optJSONArray("rules")?.length() ?: 0) + (b.optJSONArray("whitelist")?.length() ?: 0)
        } ?: 0
        val eventsRestored = root.optJSONArray("events")?.let {
            runCatching { EventLogRepository.restore(context, it) }.getOrDefault(0)
        } ?: 0
        val historyRestored = root.optJSONArray("history")?.let {
            runCatching { JumpHistoryRepository(context).restoreJson(it) }.getOrDefault(0)
        } ?: 0
        // 邮箱词表同理：format 5 及更早的备份没这一段，缺了就不动本地
        val mailHintsRestored = root.optJSONObject("mailHints")?.let {
            runCatching { MailHintStore(context).restore(it) }.getOrDefault(0)
        } ?: 0
        // 云规则版本名册同理：format 6 及更早的备份没这一段，缺了就不动本地
        // 条数要接着往下算：这一段在、却没落盘，和记录/历史那几段一样得报出来，
        // 否则导入回执说「都好了」，换机后列表上每条云规则都是「没装过 / 有新版本」
        val cloudVersionsRoot = root.optJSONObject("cloudVersions")
        val cloudVersionsInBackup = cloudVersionsRoot?.length() ?: 0
        val cloudVersionsRestored = cloudVersionsRoot?.let {
            runCatching { CloudVersionStore(context).restore(it) }.getOrDefault(0)
        } ?: 0

        // 段在、备份里也确实有内容，可一条都没恢复进来——这一段多半是坏的。
        // 不数出来的话提示照样写「已恢复」，用户要到换机之后才发现记录/历史/词表全没了。
        val mailHintsInBackup = root.optJSONObject("mailHints")?.let { hints ->
            listOf("strong", "weak", "negative").sumOf { key -> hints.optJSONArray(key)?.length() ?: 0 }
        } ?: 0
        val failedSections = listOf(
            sectionFailed(root.has("ignored"), ignoredRoot?.length() ?: 0, ignoredRestored),
            sectionFailed(root.has("smsPacks"), packsRoot?.length() ?: 0, smsPacksRestored),
            sectionFailed(root.has("block"), blockInBackupCount, if (blockRestored) 1 else 0),
            sectionFailed(root.has("events"), root.optJSONArray("events")?.length() ?: 0, eventsRestored),
            sectionFailed(root.has("history"), root.optJSONArray("history")?.length() ?: 0, historyRestored),
            sectionFailed(root.has("mailHints"), mailHintsInBackup, mailHintsRestored),
            sectionFailed(root.has("cloudVersions"), cloudVersionsInBackup, cloudVersionsRestored),
            groupsFailed,
        ).count { it }

        return ImportResult(
            prefsApplied = applied,
            rulesWritten = written,
            rulesRemoved = removed,
            groupsRestored = groupsRestored,
            snapshotSaved = snapshotSaved,
            ignoredRestored = ignoredRestored,
            smsPacksRestored = smsPacksRestored,
            blockRestored = blockRestored,
            eventsRestored = eventsRestored,
            historyRestored = historyRestored,
            mailHintsRestored = mailHintsRestored,
            failedSections = failedSections,
            groupsFailed = groupsFailed,
        )
    }
}

/**
 * 这一段算不算「坏了」：备份里确实有内容，恢复进来却是 0 条。
 *
 * 段缺失（老备份没有这一段）不算坏——那是「本来就没有」。空段（备份那一刻就是空的）也不算，
 * 导入时 `restore` 对空段本来就什么都不写。只有「有内容却一条都没进来」才值得跟用户说一句。
 */
internal fun sectionFailed(present: Boolean, expected: Int, restored: Int): Boolean =
    present && expected > 0 && restored == 0

/**
 * 分组段是不是「带着组却没恢复进来」。
 *
 * [RuleGroupRepository.importText] 对「段是空的」和「段解析不了」都返回 false，
 * 而这两种情况给用户的话完全不同：前者是备份那一刻本来就没有分组（老备份），
 * 后者是这一段坏了。混成一种说法，提示就会告诉用户「这份备份不含分组」，
 * 可文件里明明有——用户不会想到换一份备份，只会以为分组是自己弄丢的。
 */
internal fun groupsSectionFailed(present: Boolean, inBackup: Int, restored: Boolean): Boolean =
    present && inBackup > 0 && !restored

/**
 * 导入后会从本地消失几条：按 id 求差，和 [RuleRepository.replaceAll] 的删法同一口径。
 *
 * 备份里没有 id 段时（手写的老文件）只能按条数估——但也不能直接报 0，
 * 「会删掉 8 条」比「不会删任何规则」这种误导强。
 */
internal fun removedRuleCount(
    localIds: Set<String>,
    backupIds: Set<String>,
    backupCount: Int,
    hasRules: Boolean,
): Int {
    if (!hasRules) return 0
    if (backupIds.isNotEmpty()) return (localIds - backupIds).size
    return (localIds.size - backupCount).coerceAtLeast(0)
}
