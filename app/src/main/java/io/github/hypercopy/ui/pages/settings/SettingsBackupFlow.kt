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
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.RuleTransfer
import io.github.hypercopy.data.rules.RuleImportPlan
import io.github.hypercopy.data.rules.RuleImportResult
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.ui.framework.toast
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
    private val repository: SettingsRepository,
    private val onSettingsImported: () -> Unit,
) {
    // 导入是先算账再写：这两份待确认的数据放在流程里，弹窗直接读
    var showImportConfirm by mutableStateOf(false)
    var pendingImport by mutableStateOf<Pair<String, FullBackup.Preview>?>(null)
    // 同一个入口也可能喂进「只含规则」的规则包：这时走增量合并，账用规则页那套三计数
    var pendingRulePack by mutableStateOf<Pair<RuleImportPlan, RuleImportResult>?>(null)
    // 导出是否带上授权码：默认否，勾选只影响这一次导出
    var exportSecrets by mutableStateOf(false)
    var showExportCenter by mutableStateOf(false)

    /** 整机备份导出（可选带授权码）。 */
    fun exportBackup(uri: Uri) {
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val text = FullBackup.export(context, includeSecrets = exportSecrets)
                    context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray()) } != null
                }.getOrDefault(false)
            }
            context.toast(if (ok) R.string.settings_backup_export_done else R.string.settings_backup_failed)
        }
    }

    /** 只导规则包：给别的设备增量合并用，比整机备份小得多。 */
    fun exportRules(uri: Uri) {
        scope.launch {
            val exported = withContext(Dispatchers.IO) {
                runCatching {
                    val rules = RuleRepository(context).readRules()
                    val text = RuleTransfer.exportBundle(rules)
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
                            plan to RuleTransfer.countImport(plan, RuleRepository(context.applicationContext).readRules())
                        }.getOrNull()
                    }
                    val plan = packed?.first
                    val counts = packed?.second
                    when {
                        plan == null || plan.rules.isEmpty() ->
                            context.toast(R.string.rule_import_empty)

                        // 一条都不用改就不再弹确认，省一次点击
                        counts != null && counts.added == 0 && counts.updated == 0 ->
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
            if (result == null || result.prefsApplied == FullBackup.REJECT_NOT_BACKUP) {
                context.toast(R.string.settings_backup_not_ours)
            } else if (result.prefsApplied == FullBackup.REJECT_TOO_NEW) {
                context.toast(R.string.settings_backup_too_new)
            } else {
                // 开关都是 Compose 状态，导入完让上层重读；不重建 Activity 是为了留在设置页，
                // 也顺带把桌面图标、日志级别、监听服务这些副作用重放一遍
                onSettingsImported()
                context.toast(
                    if (result.groupsRestored) {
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
                    },
                )
            }
        }
    }
}