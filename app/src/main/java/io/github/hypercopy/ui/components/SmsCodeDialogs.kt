package io.github.hypercopy.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.basic.TextField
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
            Row(
                horizontalArrangement = Arrangement.spacedBy(SpacingSm),
                modifier = Modifier.fillMaxWidth(),
            ) {
                TextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismissRequest,
                    modifier = Modifier.weight(1f),
                )
                TextButton(
                    text = stringResource(R.string.action_save),
                    onClick = { onSave(value) },
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            }
        }
    }
}
