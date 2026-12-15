package io.github.hypercopy.ui.pages.rules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.RuleDuplicates
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.ui.framework.SpacingSm
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.window.WindowDialog

/**
 * 规则编辑页的保存链路：判重 → （必要时）请用户确认 → 落盘。
 *
 * 和导入那边（[RuleImportFlow]）对称：页面只管把表单字段拼成 [RuleConfig]，
 * 「要不要问一句」「在哪个线程写盘」「写完回哪儿」都在这里。
 * 以前这段混在点击回调里，读库、比对、写盘、提示四件事挤在一个 lambda 中，
 * 而且写盘还挂在 UI 线程上。
 */
internal class RuleEditorSaveFlow(
    private val repository: RuleRepository,
    private val scope: CoroutineScope,
    private val onSaved: () -> Unit,
    private val onFailed: () -> Unit,
) {
    /** 正在读库或写盘：按钮据此置灰，连点不会存出两条。 */
    var saving by mutableStateOf(false)
        private set

    /** 需要用户再点一次「仍要保存」时，待保存的内容与原因。 */
    var pending by mutableStateOf<PendingSave?>(null)
        private set

    /**
     * 提交一条规则。
     *
     * [blankTrigger] 由页面判断（触发正则一条都没填），这里只负责连带判重一起收成一次确认。
     */
    fun submit(rule: RuleConfig, blankTrigger: Boolean) {
        if (saving) return
        saving = true
        scope.launch {
            val existing = withContext(Dispatchers.IO) {
                runCatching { repository.readRules() }.getOrDefault(emptyList())
            }
            val duplicate = existing.firstOrNull { it.id != rule.id && RuleDuplicates.sameBody(it, rule) }
            saving = false
            if (blankTrigger || duplicate != null) {
                pending = PendingSave(rule, blankTrigger, duplicate?.name)
            } else {
                persist(rule)
            }
        }
    }

    fun dismiss() {
        pending = null
    }

    fun confirm() {
        val rule = pending?.rule ?: return
        pending = null
        persist(rule)
    }

    /** 读写都在 IO 上；成功才回调返回上一页，失败留在原地不丢用户输入。 */
    private fun persist(rule: RuleConfig) {
        saving = true
        scope.launch {
            val saved = withContext(Dispatchers.IO) { runCatching { repository.saveRule(rule) }.isSuccess }
            saving = false
            if (saved) onSaved() else onFailed()
        }
    }
}

/** 保存前的待确认项：[blankTrigger] 触发正则空着，[duplicateName] 是撞上的那条规则的名字。 */
internal data class PendingSave(
    val rule: RuleConfig,
    val blankTrigger: Boolean,
    val duplicateName: String?,
)

/** 把两项待确认原因写成正文，两条都命中就分两段。 */
@Composable
internal fun RuleSaveConfirmDialog(
    pending: PendingSave?,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    if (pending == null) return
    val summary = buildList {
        if (pending.blankTrigger) add(stringResource(R.string.editor_confirm_blank_trigger))
        pending.duplicateName?.let { add(stringResource(R.string.editor_confirm_duplicate, it)) }
    }.joinToString("\n\n")
    WindowDialog(
        title = stringResource(R.string.editor_confirm_save_title),
        summary = summary,
        show = true,
        onDismissRequest = onDismiss,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(SpacingSm), modifier = Modifier.fillMaxWidth()) {
            TextButton(
                text = stringResource(R.string.action_keep_editing),
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                text = stringResource(R.string.action_save_anyway),
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
                colors = ButtonDefaults.textButtonColorsPrimary(),
            )
        }
    }
}