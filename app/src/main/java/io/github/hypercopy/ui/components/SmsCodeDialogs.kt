package io.github.hypercopy.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.sms.SmsCodeExtractor
import io.github.hypercopy.ui.framework.SpacingMd
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

/**
 * 一个通用的单输入框弹窗：关键词、正则都用它。
 *
 * 每次 show 变 true 时把 initial 重新灌进输入框，避免上次编辑了一半的内容留在下一次。
 */
@Composable
internal fun SmsCodeTextDialog(
    show: Boolean,
    title: String,
    summary: String,
    initial: String,
    placeholder: String,
    singleLine: Boolean,
    onDismissRequest: () -> Unit,
    onSave: (String) -> Unit,
) {
    var value by remember(show, initial) { mutableStateOf(initial) }

    WindowDialog(
        title = title,
        summary = summary,
        show = show,
        onDismissRequest = onDismissRequest,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpacingMd)) {
            TextField(
                value = value,
                onValueChange = { value = it },
                label = placeholder,
                singleLine = singleLine,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismissRequest,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(20.dp))
                TextButton(
                    text = stringResource(R.string.action_save),
                    onClick = { onSave(value) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

/**
 * 验证码测试弹窗：贴一条短信，用当前的关键词和正则跑一遍，直接看能不能认出来。
 *
 * 规则是自己填的，填错了只能靠一条真短信去试，所以这个入口比什么都实用。
 */
@Composable
internal fun SmsCodeTestDialog(
    show: Boolean,
    keywords: String,
    pattern: String,
    onDismissRequest: () -> Unit,
) {
    var body by remember(show) { mutableStateOf("") }
    var result by remember(show) { mutableStateOf<String?>(null) }
    var tested by remember(show) { mutableStateOf(false) }

    WindowDialog(
        title = stringResource(R.string.settings_sms_code_test),
        summary = stringResource(R.string.sms_code_test_summary),
        show = show,
        onDismissRequest = onDismissRequest,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpacingMd)) {
            TextField(
                value = body,
                onValueChange = {
                    body = it
                    tested = false
                    result = null
                },
                label = stringResource(R.string.sms_code_test_hint),
                modifier = Modifier.fillMaxWidth().height(96.dp),
            )
            Text(
                text = if (!tested) {
                    ""
                } else if (result != null) {
                    stringResource(R.string.sms_code_test_hit, result!!)
                } else {
                    stringResource(R.string.sms_code_test_miss)
                },
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Row(modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismissRequest,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(20.dp))
                TextButton(
                    text = stringResource(R.string.sms_code_test_run),
                    onClick = {
                        result = SmsCodeExtractor.test(body, keywords, pattern)
                        tested = true
                    },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}
