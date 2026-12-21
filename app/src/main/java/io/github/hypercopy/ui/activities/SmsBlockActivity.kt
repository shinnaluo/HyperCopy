package io.github.hypercopy.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.data.AppIoScope
import io.github.hypercopy.data.block.BlockDraftError
import io.github.hypercopy.data.block.SmsBlockConfig
import io.github.hypercopy.data.block.SmsBlockDraft
import io.github.hypercopy.data.block.SmsBlockRepository
import io.github.hypercopy.ui.components.BlockRuleDialog
import io.github.hypercopy.ui.components.SmsCodeTextDialog
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PageTopInset
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.pages.smsblock.SmsBlockPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 短信拦截规则。
 *
 * 界面上的开关立刻跟手（先改内存再落盘）；写盘失败就把状态回滚并提示，
 * 否则用户以为规则生效了，实际下一次读还是老样子。
 */
class SmsBlockActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val repository = remember { SmsBlockRepository(applicationContext) }
            var config by remember { mutableStateOf<SmsBlockConfig?>(null) }
            var showRuleDialog by remember { mutableStateOf(false) }
            var showWhitelistDialog by remember { mutableStateOf(false) }

            LaunchedEffect(repository) {
                config = withContext(Dispatchers.IO) { repository.read() }
            }

            /** 改内存 → 落盘；落盘失败回滚并提示，别让界面和文件说两套话。 */
            fun persist(update: (SmsBlockConfig) -> SmsBlockConfig?) {
                val previous = config ?: return
                val next = update(previous) ?: return
                config = next
                AppIoScope.launch {
                    val ok = withContext(Dispatchers.IO) { repository.write(next) }
                    if (!ok) {
                        runOnUiThread {
                            config = previous
                            this@SmsBlockActivity.toast(R.string.sms_block_save_failed)
                        }
                    }
                }
            }

            HyperCopyTheme(registryOwner = this@SmsBlockActivity) {
                SecondaryPageScaffold(
                    title = stringResource(R.string.sms_block_title),
                    onBack = ::finish,
                ) { paddingValues, scrollModifier ->
                    SmsBlockPage(
                        config = config ?: SmsBlockConfig(),
                        onToggleEnabled = { enabled -> persist { SmsBlockDraft.setEnabled(it, enabled) } },
                        onToggleRule = { rule, enabled ->
                            persist { SmsBlockDraft.setRuleEnabled(it, rule.id, enabled) }
                        },
                        onDeleteRule = { rule -> persist { SmsBlockDraft.removeRule(it, rule.id) } },
                        onAddRule = { showRuleDialog = true },
                        onAddWhitelist = { showWhitelistDialog = true },
                        onDeleteWhitelist = { entry -> persist { SmsBlockDraft.removeWhitelist(it, entry) } },
                        modifier = scrollModifier,
                        topContentPadding = paddingValues.calculateTopPadding() + PageTopInset,
                        bottomContentPadding = paddingValues.calculateBottomPadding() + PageBottomInset,
                    )

                    BlockRuleDialog(
                        show = showRuleDialog,
                        onDismissRequest = { showRuleDialog = false },
                        onSave = { target, pattern, action ->
                            val current = config
                            val error = current?.let { SmsBlockDraft.validate(it, target, pattern) }
                            if (current == null || error != null) {
                                toast(errorMessage(error))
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
                            val current = config
                            val next = current?.let { SmsBlockDraft.addWhitelist(it, value) }
                            if (next == null) {
                                toast(R.string.sms_block_error_invalid)
                            } else {
                                persist { SmsBlockDraft.addWhitelist(it, value) }
                                showWhitelistDialog = false
                            }
                        },
                    )
                }
            }
        }
    }

    private fun errorMessage(error: BlockDraftError?): Int = when (error) {
        BlockDraftError.Empty -> R.string.sms_block_error_empty
        BlockDraftError.NotDigits -> R.string.sms_block_error_not_digits
        BlockDraftError.TooShort -> R.string.sms_block_error_too_short
        BlockDraftError.BadRegex -> R.string.sms_block_error_bad_regex
        BlockDraftError.Duplicate -> R.string.sms_block_error_duplicate
        null -> R.string.sms_block_save_failed
    }
}
