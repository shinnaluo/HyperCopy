package io.github.hypercopy.ui.pages.smsblock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import io.github.hypercopy.R
import io.github.hypercopy.data.AppIoScope
import io.github.hypercopy.data.block.BlockDraftError
import io.github.hypercopy.data.block.SmsBlockConfig
import io.github.hypercopy.data.block.SmsBlockDraft
import io.github.hypercopy.data.block.SmsBlockRepository
import io.github.hypercopy.ui.components.BlockRuleDialog
import io.github.hypercopy.ui.components.SmsCodeTextDialog
import io.github.hypercopy.ui.components.LoadingPage
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 带状态的拦截规则：读配置、改配置、写盘失败回滚，页面只负责画。
 *
 * 和 [SmsCodeRulesSection] 一样，是从 `SmsBlockActivity` 里抽出来的：独立页面和
 * 规则页的「拦截」分区共用这一份，别在两处各写一套「先改内存再落盘」的逻辑。
 */
@Composable
fun SmsBlockSection(
    modifier: Modifier = Modifier,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = PageBottomInset,
) {
    val context = LocalContext.current
    val repository = remember { SmsBlockRepository(context.applicationContext) }
    var config by remember { mutableStateOf<SmsBlockConfig?>(null) }
    var showRuleDialog by remember { mutableStateOf(false) }
    var showWhitelistDialog by remember { mutableStateOf(false) }

    LaunchedEffect(repository) {
        config = withContext(Dispatchers.IO) { runCatching { repository.read() }.getOrNull() }
    }

    /** 改内存 → 落盘；落盘失败回滚并提示，别让界面和文件说两套话。 */
    fun persist(update: (SmsBlockConfig) -> SmsBlockConfig?) {
        val previous = config ?: return
        val next = update(previous) ?: return
        config = next
        // 写盘走全局 IO 作用域：页面切走、甚至 Activity 关掉，这次写也应该写完
        AppIoScope.launch {
            val ok = withContext(Dispatchers.IO) { runCatching { repository.write(next) }.getOrDefault(false) }
            if (!ok) {
                config = previous
                context.toast(R.string.sms_block_save_failed)
            }
        }
    }

    val current = config
    if (current == null) {
        LoadingPage(modifier = modifier)
        return
    }

    SmsBlockPage(
        config = current,
        onToggleEnabled = { enabled -> persist { SmsBlockDraft.setEnabled(it, enabled) } },
        onToggleRule = { rule, enabled -> persist { SmsBlockDraft.setRuleEnabled(it, rule.id, enabled) } },
        onDeleteRule = { rule -> persist { SmsBlockDraft.removeRule(it, rule.id) } },
        onAddRule = { showRuleDialog = true },
        onAddWhitelist = { showWhitelistDialog = true },
        onDeleteWhitelist = { entry -> persist { SmsBlockDraft.removeWhitelist(it, entry) } },
        modifier = modifier,
        topContentPadding = topContentPadding,
        bottomContentPadding = bottomContentPadding,
    )

    BlockRuleDialog(
        show = showRuleDialog,
        onDismissRequest = { showRuleDialog = false },
        onSave = { target, pattern, action ->
            val now = config
            val error = now?.let { SmsBlockDraft.validate(it, target, pattern) }
            if (now == null || error != null) {
                context.toast(errorMessage(error))
            } else {
                persist {
                    SmsBlockDraft.addRule(
                        config = it,
                        id = "block-${System.currentTimeMillis()}",
                        target = target,
                        raw = pattern,
                        action = action,
                    )
                }
                showRuleDialog = false
            }
        },
    )

    SmsCodeTextDialog(
        show = showWhitelistDialog,
        title = stringResource(R.string.sms_block_add_whitelist),
        summary = stringResource(R.string.sms_block_add_whitelist_summary),
        initial = "",
        placeholder = stringResource(R.string.sms_block_whitelist_placeholder),
        singleLine = true,
        onDismissRequest = { showWhitelistDialog = false },
        onSave = { value ->
            val now = config
            val next = now?.let { SmsBlockDraft.addWhitelist(it, value) }
            if (next == null) {
                context.toast(R.string.sms_block_error_invalid)
            } else {
                persist { SmsBlockDraft.addWhitelist(it, value) }
                showWhitelistDialog = false
            }
        },
    )
}

/** 校验错误统一在这里翻成文案，两个入口共用一套。 */
private fun errorMessage(error: BlockDraftError?): Int = when (error) {
    BlockDraftError.Empty -> R.string.sms_block_error_empty
    BlockDraftError.NotDigits -> R.string.sms_block_error_not_digits
    BlockDraftError.TooShort -> R.string.sms_block_error_too_short
    BlockDraftError.BadRegex -> R.string.sms_block_error_bad_regex
    BlockDraftError.Duplicate -> R.string.sms_block_error_duplicate
    null -> R.string.sms_block_save_failed
}
