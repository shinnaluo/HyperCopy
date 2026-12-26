package io.github.hypercopy.ui.pages.settings

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.data.FileStamp
import io.github.hypercopy.data.settings.FullBackup
import io.github.hypercopy.data.rules.RuleGroupRepository
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleTransfer
import io.github.hypercopy.data.rules.RuleImportPlan
import io.github.hypercopy.data.rules.RuleImportResult
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.framework.toastLong
import io.github.hypercopy.ui.pages.rules.ruleImportNothingMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 设置页的备份/导出/导入流程。
 *
 * 原来这一整套（4 个 launcher 的回调体、导入预检三分支、`runImport`、三个弹窗的状态）
 * 全挤在 SettingsPage 的组合函数里，页面主函数光读代码就得先翻过 150 行 IO 逻辑。
 * 现在页面只管「点哪个按钮 → 交给 launcher」，具体读文件、判类型、写盘、提示都在这里。
 *
 * 状态放在类里用 `mutableStateOf`，Compose 读属性照样会订阅重组。
 */
internal class SettingsBackupFlow(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onSettingsImported: () -> Unit,
) {
    // 导入是先算账再写：这两份待确认的数据放在流程里，弹窗直接读
    var showImportConfirm by mutableStateOf(false)
    var pendingImport by mutableStateOf<Pair<String, FullBackup.Preview>?>(null)
    // 同一个入口也可能喂进「只含规则」的规则包：这时走增量合并，账用规则页那套三计数
    var pendingRulePack by mutableStateOf<Pair<RuleImportPlan, RuleImportResult>?>(null)
    // 导出是否带上授权码：默认带，整机备份的意义就是换机不用再折腾；
    // 不想让文件里出现原文的，在导出中心把开关关掉即走脱敏
    var exportSecrets by mutableStateOf(true)
    var showExportCenter by mutableStateOf(false)

    /**
     * 整机备份导出（可选带授权码）。
     *
     * 文件写成了才叫导出成功；但「写成了」不等于「内容齐了」——某一段读失败时
     * [`FullBackup.export`] 会拿空段顶上，文件照样是合法 JSON。所以这里分三种收尾：
     * 写不进去按失败说，缺段要说清缺了几段，全须全尾才报「已导出」。
     */
    fun exportBackup(uri: Uri) {
        scope.launch {
            // -1 写盘失败；0 完整；>0 缺了几段
            val missing = withContext(Dispatchers.IO) {
                runCatching {
                    val exported = FullBackup.export(context, includeSecrets = exportSecrets)
                    val written =
                        context.contentResolver.openOutputStream(uri)?.use { it.write(exported.text.toByteArray()) } != null
                    if (written) exported.missingSections.size else -1
                }.getOrDefault(-1)
            }
            when {
                missing < 0 -> context.toast(R.string.settings_backup_failed)
                missing == 0 -> context.toast(R.string.settings_backup_export_done)
                else -> context.toastLong(
                    context.getString(R.string.settings_backup_export_incomplete, missing),
                )
            }
        }
    }

    /**
     * 只导规则包：给别的设备增量合并用，比整机备份小得多。
     *
     * 规则一起带上它们所在的分组：规则里只有 `groupKey` 这个 id，分组名、大类、组间顺序
     * 都在 `rule_groups.json` 里，不带过去对方就只剩一堆「未分组」。
     * 一条规则都没有时干脆不写文件——导出一个空包，对方导入还得先被「没有可导入的规则」劝退。
     */
    fun exportRules(uri: Uri) {
        scope.launch {
            val rules = withContext(Dispatchers.IO) { RuleRepository(context).readRules() }
            if (rules.isEmpty()) {
                context.toast(R.string.rule_export_empty)
                return@launch
            }
            val exported = withContext(Dispatchers.IO) {
                runCatching {
                    val groups = RuleTransfer.groupsFor(rules, RuleGroupRepository(context).read().groups)
                    val text = RuleTransfer.exportBundle(rules, groups = groups)
                    val ok = context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } != null
                    if (ok) rules.size else -1
                }.getOrDefault(-1)
            }
            context.toast(
                if (exported >= 0) {
                    context.getString(R.string.rule_toast_exported_count, exported)
                } else {
                    context.getString(R.string.settings_backup_failed)
                },
            )
        }
    }

    /** 导出日志：排查问题时让用户直接把文件发过来。 */
    fun exportLog(uri: Uri) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val text = HyperLog.dump()
                    context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } != null
                }.getOrDefault(false)
            }
            context.toast(if (ok) R.string.diagnostics_log_exported else R.string.settings_backup_failed)
        }
    }

    /** 日志文件名，页面点「导出日志」时用。 */
    fun logFileName(): String = FileStamp.fileName("hypercopy-log", "txt")

    /**
     * 选完文件后的预检：只读不写，先把「这是什么、会改多少」算清楚。
     *
     * 认不出来就直接说明白：以前任何 JSON 都会被当成备份、导进去还报「已恢复 0 项」。
     */
    fun import(picked: Uri) {
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(picked)
                        ?.bufferedReader()
                        ?.use { it.readText() }
                        .orEmpty()
                }.getOrNull()
            }
            if (text.isNullOrBlank()) {
                context.toast(R.string.settings_backup_failed)
                return@launch
            }
            val preview = withContext(Dispatchers.IO) { FullBackup.preview(context, text) }
            // 先认文件再决定走哪条导入路径：整包备份按快照恢复，只含 rules 的规则包按条数增量合并
            val kind = withContext(Dispatchers.IO) { FullBackup.detect(text) }
            when {
                kind == FullBackup.ImportKind.RULES -> {
                    val packed = withContext(Dispatchers.IO) {
                        runCatching {
                            val plan = RuleTransfer.planImport(text, context)
                            plan to RuleTransfer.countImport(
                                plan = plan,
                                existing = RuleRepository(context.applicationContext).readRules(),
                                existingGroups = RuleGroupRepository(context.applicationContext).read().groups,
                            )
                        }.getOrNull()
                    }
                    val plan = packed?.first
                    val counts = packed?.second
                    when {
                        // 规则页那边也是这条口径：「包里有规则但全被挡下来」要说清条数与第一条原因
                        plan == null ->
                            context.toast(R.string.rule_import_empty)

                        plan.rules.isEmpty() ->
                            context.toastLong(ruleImportNothingMessage(context, plan))

                        // 一条都不用改就不再弹确认，省一次点击
                        counts != null && counts.added == 0 && counts.updated == 0 && counts.groupsAdded == 0 ->
                            context.toast(context.getString(R.string.rule_import_all_same, counts.unchanged))

                        counts == null -> context.toast(R.string.settings_backup_not_ours)

                        else -> pendingRulePack = plan to counts
                    }
                }

                kind == FullBackup.ImportKind.UNKNOWN || preview == null ||
                    preview.verdict == FullBackup.Verdict.NOT_BACKUP ->
                    context.toast(R.string.settings_import_unknown)

                preview.verdict == FullBackup.Verdict.TOO_NEW ->
                    context.toast(R.string.settings_backup_too_new)

                else -> {
                    pendingImport = text to preview
                    showImportConfirm = true
                }
            }
        }
    }

    /** 用户确认后真正写盘：全量覆盖，写多少条、删多少条都报出来。 */
    fun runImport(text: String) {
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { FullBackup.import(context, text) }.getOrNull()
            }
            if (result == null) {
                // 抛异常 = 读写中途出错（磁盘满、文件损坏）。以前这一支和「不是本 App 的备份」
                // 共用一句提示，等于告诉用户「你这份文件不对」——他很可能就此把一份好好的备份删了
                context.toast(R.string.settings_backup_failed)
            } else if (result.prefsApplied == FullBackup.REJECT_NOT_BACKUP) {
                context.toast(R.string.settings_backup_not_ours)
            } else if (result.prefsApplied == FullBackup.REJECT_TOO_NEW) {
                context.toast(R.string.settings_backup_too_new)
            } else {
                // 开关都是 Compose 状态，导入完让上层重读；不重建 Activity 是为了留在设置页，
                // 也顺带把桌面图标、日志级别、监听服务这些副作用重放一遍
                onSettingsImported()
                // 三段附属数据的条数单独补一句：主文案只说设置与规则，用户看不到记录、
                // 跳转历史、邮箱词表到底回没回来——这几项恰恰是「换机之后才发现少了」的东西
                val sideRestored = result.eventsRestored + result.historyRestored + result.mailHintsRestored
                val sideLine = if (sideRestored > 0) {
                    "\n" + context.getString(
                        R.string.settings_backup_import_side_restored,
                        result.eventsRestored,
                        result.historyRestored,
                        result.mailHintsRestored,
                    )
                } else {
                    ""
                }
                // 确认框里承诺过「删过的云规则名册、短信关键词包会一并恢复」，恢复完却只字不提：
                // 这两个数 ImportResult 早就带着，之前没人读，等于承诺了不交代
                val rosterLine = if (result.ignoredRestored + result.smsPacksRestored > 0) {
                    "\n" + context.getString(
                        R.string.settings_backup_import_roster_restored,
                        result.ignoredRestored,
                        result.smsPacksRestored,
                    )
                } else {
                    ""
                }
                // 备份里明明有内容、恢复进来却是 0 条：主文案照样说「已恢复」，这里必须补一句，
                // 否则用户要到换机之后才发现记录/历史/词表是空的
                val failLine = if (result.failedSections > 0) {
                    "\n" + context.getString(
                        R.string.settings_backup_import_sections_failed,
                        result.failedSections,
                    )
                } else {
                    ""
                }
                // 备份带着分组、可这一段坏了：主文案不能再套「这份备份不含分组」那句，
                // 得说清是分组没恢复、规则已按现有分组重新归类
                val groupsLine = if (result.groupsFailed) {
                    "\n" + context.getString(R.string.settings_backup_import_groups_failed)
                } else {
                    ""
                }
                context.toastLong(
                    (if (result.groupsRestored || result.groupsFailed) {
                        context.getString(
                            if (result.snapshotSaved) {
                                R.string.settings_backup_import_done_undoable
                            } else {
                                R.string.settings_backup_import_done
                            },
                            result.prefsApplied.coerceAtLeast(0),
                            result.rulesWritten,
                            result.rulesRemoved,
                        )
                    } else {
                        context.getString(
                            R.string.settings_backup_import_legacy,
                            result.prefsApplied.coerceAtLeast(0),
                            result.rulesWritten,
                            result.rulesRemoved,
                        )
                    }) + sideLine + rosterLine + groupsLine + failLine,
                )
            }
        }
    }
}