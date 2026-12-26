package io.github.hypercopy.ui.pages.rules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.data.AppIoScope
import io.github.hypercopy.data.mail.MailHintRemote
import io.github.hypercopy.data.mail.MailHintRules
import io.github.hypercopy.data.mail.MailHintStore
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.components.LoadingPage
import io.github.hypercopy.ui.components.SettingsRow
import io.github.hypercopy.ui.components.SmsCodeTextDialog
import io.github.hypercopy.ui.components.SmallIconButton
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.ListRowVerticalPadding
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.StatusColors
import io.github.hypercopy.ui.framework.pageContentPadding
import io.github.hypercopy.ui.framework.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Add
import top.yukonga.miuix.kmp.icon.extended.Delete
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 「邮箱提取」分区：邮箱标题判据（强意图 / 弱意图 / 负向）的可视化与修改入口。
 *
 * 这三组词原本写死在 `MailIntent` 里，加一个说法就得发一版。现在词表落在文件里，
 * 页面负责三件事：看得见（三组词全列出来）、改得动（逐条删、按组加、恢复内置）、
 * 追得上（从云端 `mail/hints.json` 整份拉取覆盖）。
 *
 * 判据只影响「通知里没有数字时要不要立刻去收一次信」，不改验证码提取本身的规则，
 * 所以这里不提供「测试」按钮——真要看效果，收发一封邮件比点按钮直观。
 */
@Composable
fun MailExtractSection(
    modifier: Modifier = Modifier,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = PageBottomInset,
) {
    val context = LocalContext.current
    val store = remember { MailHintStore(context.applicationContext) }
    val settings = remember { SettingsRepository(context.applicationContext) }
    var rules by remember { mutableStateOf<MailHintRules?>(null) }
    var downloading by remember { mutableStateOf(false) }
    // 哪个分组在等着输入新词：null 表示没有弹窗
    var addingTo by remember { mutableStateOf<MailWordGroup?>(null) }

    LaunchedEffect(store) {
        rules = withContext(Dispatchers.IO) { store.current() }
    }

    val current = rules
    if (current == null) {
        LoadingPage(modifier = modifier)
        return
    }

    MailExtractPage(
        rules = current,
        downloading = downloading,
        onDownload = {
            if (!downloading) {
                downloading = true
                AppIoScope.launch {
                    val remote = withContext(Dispatchers.IO) {
                        MailHintRemote.fetch(settings.readCloudSource())
                    }
                    // saved 为 true 已经蕴含「拉到了内容」（上面短路求值），这里不用再判一次非空：
                    // 多写一个 remote != null 编译器会直接报「条件恒为真」，而且把真正的失败原因
                    // （没拉到 / 存盘失败）混成同一个分支，读代码时看不出是哪种
                    val saved = remote != null && withContext(Dispatchers.IO) { store.save(remote) }
                    downloading = false
                    if (saved) {
                        rules = remote
                        context.toast(context.getString(R.string.mail_rules_download_ok, remote.version))
                    } else {
                        context.toast(R.string.mail_rules_download_failed)
                    }
                }
            }
        },
        onReset = {
            AppIoScope.launch {
                val ok = withContext(Dispatchers.IO) { store.resetToBuiltIn() }
                if (ok) {
                    rules = withContext(Dispatchers.IO) { store.current() }
                    context.toast(R.string.mail_rules_reset_done)
                } else {
                    context.toast(R.string.mail_rules_save_failed)
                }
            }
        },
        onDelete = { group, word ->
            AppIoScope.launch {
                val ok = withContext(Dispatchers.IO) { store.update { live -> group.without(live, word) } }
                if (ok) {
                    rules = withContext(Dispatchers.IO) { store.current() }
                } else {
                    context.toast(R.string.mail_rules_save_failed)
                }
            }
        },
        onAdd = { group -> addingTo = group },
        modifier = modifier,
        topContentPadding = topContentPadding,
        bottomContentPadding = bottomContentPadding,
    )

    val target = addingTo
    if (target != null) {
        SmsCodeTextDialog(
            show = true,
            title = stringResource(R.string.mail_rules_add_title, stringResource(target.titleRes)),
            summary = stringResource(R.string.mail_rules_add_summary),
            initial = "",
            placeholder = stringResource(R.string.mail_rules_add_placeholder),
            singleLine = true,
            onDismissRequest = { addingTo = null },
            onSave = { value ->
                if (value.isBlank()) {
                    context.toast(R.string.mail_rules_add_empty)
                } else {
                    AppIoScope.launch {
                        val ok = withContext(Dispatchers.IO) { store.update { live -> target.with(live, value) } }
                        if (ok) {
                            rules = withContext(Dispatchers.IO) { store.current() }
                        } else {
                            context.toast(R.string.mail_rules_save_failed)
                        }
                    }
                    addingTo = null
                }
            },
        )
    }
}

@Composable
private fun MailExtractPage(
    rules: MailHintRules,
    downloading: Boolean,
    onDownload: () -> Unit,
    onReset: () -> Unit,
    onDelete: (MailWordGroup, String) -> Unit,
    onAdd: (MailWordGroup) -> Unit,
    modifier: Modifier = Modifier,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = PageBottomInset,
) {
    LazyColumn(
        modifier = modifier.fillMaxWidth(),
        contentPadding = pageContentPadding(top = topContentPadding, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(SpacingMd),
    ) {
        item {
            Card {
                SettingsRow(
                    icon = MiuixIcons.Refresh,
                    title = stringResource(R.string.mail_rules_download),
                    summary = if (downloading) {
                        stringResource(R.string.mail_rules_downloading)
                    } else {
                        stringResource(R.string.mail_rules_download_summary)
                    },
                    onClick = onDownload,
                )
                SettingsRow(
                    title = stringResource(R.string.mail_rules_reset),
                    summary = stringResource(R.string.mail_rules_reset_summary),
                    onClick = onReset,
                )
                Hint(stringResource(R.string.mail_rules_source, sourceText(rules)))
            }
        }

        MailWordGroup.values().forEach { group ->
            item {
                GroupHeader(
                    topPadding = 0.dp,
                    text = stringResource(group.titleRes, group.words(rules).size),
                )
            }
            item {
                Card {
                    val words = group.words(rules)
                    if (words.isEmpty()) {
                        Hint(stringResource(R.string.mail_rules_group_empty))
                    } else {
                        words.forEach { word ->
                            SettingsRow(
                                title = word,
                                summary = "",
                                trailing = {
                                    SmallIconButton(
                                        icon = MiuixIcons.Delete,
                                        contentDescription = stringResource(R.string.action_delete),
                                        tint = StatusColors.Danger,
                                        onClick = { onDelete(group, word) },
                                    )
                                },
                            )
                        }
                    }
                    SettingsRow(
                        icon = MiuixIcons.Add,
                        title = stringResource(R.string.mail_rules_add),
                        summary = stringResource(R.string.mail_rules_add_row_summary),
                        onClick = { onAdd(group) },
                    )
                }
            }
        }

        item { Hint(stringResource(R.string.mail_rules_footer)) }
    }
}

/** 三组词的分组枚举：删词、加词都要指明动的是哪一组。 */
private enum class MailWordGroup(val titleRes: Int) {
    Strong(R.string.mail_rules_group_strong),
    Weak(R.string.mail_rules_group_weak),
    Negative(R.string.mail_rules_group_negative),
    ;

    fun words(rules: MailHintRules): List<String> = when (this) {
        Strong -> rules.strong
        Weak -> rules.weak
        Negative -> rules.negative
    }

    fun with(rules: MailHintRules, word: String): MailHintRules = when (this) {
        Strong -> rules.withStrong(rules.strong + word)
        Weak -> rules.withWeak(rules.weak + word)
        Negative -> rules.withNegative(rules.negative + word)
    }

    fun without(rules: MailHintRules, word: String): MailHintRules = when (this) {
        Strong -> rules.withStrong(rules.strong - word)
        Weak -> rules.withWeak(rules.weak - word)
        Negative -> rules.withNegative(rules.negative - word)
    }
}

/** 来源行：内置 / 云端（带版本）/ 自己改过，三种说法分开，免得用户以为词表是钉死的。 */
@Composable
private fun sourceText(rules: MailHintRules): String = when (rules.source) {
    MailHintRules.SOURCE_CLOUD -> stringResource(R.string.mail_rules_source_cloud, rules.version)
    MailHintRules.SOURCE_EDITED -> stringResource(R.string.mail_rules_source_edited)
    else -> stringResource(R.string.mail_rules_source_builtin)
}

/** 卡片里的说明文字：和拦截页那个 Hint 一样，只是这边要放在卡片底部。 */
@Composable
private fun Hint(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = CardInnerPadding, vertical = ListRowVerticalPadding),
        verticalArrangement = Arrangement.spacedBy(SpacingSm),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}
