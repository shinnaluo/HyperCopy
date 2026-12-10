package io.github.hypercopy.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.sms.SmsCodeRecord
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 验证码记录：最近 50 条，点一条就把那条验证码重新放进剪贴板。
 *
 * 通知划掉、剪贴板被别的复制覆盖掉之后，这里是唯一还能找回上一个码的地方。
 * 记录只存在本机应用私有目录，不进云、不上报。
 */
@Composable
internal fun SmsCodeRecordsDialog(
    show: Boolean,
    records: List<SmsCodeRecord>,
    onDismissRequest: () -> Unit,
    onCopy: (String) -> Unit,
    onDelete: (Long) -> Unit,
    onClear: () -> Unit,
    onRefresh: () -> Unit = {},
) {
    // 清空不可逆：第一次点只换成确认文案，再点一次才真删
    var confirmingClear by remember(show) { mutableStateOf(false) }

    // 「刚刚 / N 分钟前」需要一个随时间走的 now。以前每行各起一个 30 秒循环，
    // 列满 50 条就是 50 个协程；现在只在弹窗这一层留一个，往下传。
    var now by remember(show) { mutableStateOf(System.currentTimeMillis()) }

    // 弹窗开着的时候来新短信就看不到，定期读一次，关掉页面就停
    LaunchedEffect(show) {
        while (show) {
            delay(2_000)
            now = System.currentTimeMillis()
            onRefresh()
        }
    }

    WindowDialog(
        title = stringResource(R.string.sms_code_records_title),
        summary = if (records.isEmpty()) {
            stringResource(R.string.sms_code_records_empty)
        } else {
            stringResource(R.string.sms_code_records_summary, records.size)
        },
        show = show,
        onDismissRequest = onDismissRequest,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (records.isNotEmpty()) {
                LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp)) {
                    items(records) { record ->
                        RecordRow(record = record, now = now, onCopy = onCopy, onDelete = onDelete)
                    }
                }
            }
            Row(modifier = Modifier.fillMaxWidth()) {
                TextButton(
                    text = if (confirmingClear) {
                        stringResource(R.string.sms_code_records_clear_confirm)
                    } else {
                        stringResource(R.string.sms_code_records_clear)
                    },
                    onClick = {
                        if (confirmingClear) {
                            onClear()
                            confirmingClear = false
                        } else {
                            confirmingClear = true
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(20.dp))
                TextButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onDismissRequest,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun RecordRow(
    record: SmsCodeRecord,
    now: Long,
    onCopy: (String) -> Unit,
    onDelete: (Long) -> Unit,
) {
    val time = remember(record.time) {
        SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(record.time))
    }
    // 翻记录时最想知道的是「这个码还有没有效」，所以把相对时间顶到前面
    val age = ageLabel(record.time, now)
    val source = record.company.ifBlank { record.sender }.ifBlank { "SMS" }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .clickable { onCopy(record.code) },
        ) {
            Text(
                text = source,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = "$age · $time · ${record.code}",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                // 已填入 > 已复制 > 未复制：没开写剪贴板、也没点过的码要如实说没复制
                text = when {
                    record.filled -> stringResource(R.string.sms_code_records_filled)
                    record.copied -> stringResource(R.string.sms_code_records_copied)
                    else -> stringResource(R.string.sms_code_records_not_copied)
                },
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = stringResource(R.string.sms_code_records_delete),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.clickable { onDelete(record.time) },
            )
        }
    }
}

@Composable
private fun ageLabel(time: Long, now: Long): String {
    val minutes = ((now - time) / 60_000L).coerceAtLeast(0L)
    return when {
        minutes < 1L -> stringResource(R.string.sms_code_age_now)
        minutes < 60L -> stringResource(R.string.sms_code_age_minutes, minutes.toInt())
        minutes < 24L * 60L -> stringResource(R.string.sms_code_age_hours, (minutes / 60L).toInt())
        else -> stringResource(R.string.sms_code_age_days, (minutes / (24L * 60L)).toInt())
    }
}