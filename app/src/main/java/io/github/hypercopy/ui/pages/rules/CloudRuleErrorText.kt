package io.github.hypercopy.ui.pages.rules

import androidx.annotation.StringRes
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.CloudRuleError
import io.github.hypercopy.data.rules.CloudRuleException

/**
 * 云端规则的失败原因 -> 一句人话。
 *
 * `CloudRuleException.message` 是枚举名（`NetworkError`、`ParseFailed` …），之前被直接丢到
 * 错误卡和下载失败的 toast 里，中文界面上蹦出一个英文内部标识，用户既看不懂也不知道该干什么。
 * 这里把五类错误各翻一句，认不出来的兜底成「加载失败」。
 */
@StringRes
internal fun cloudRuleErrorTextRes(error: Throwable?): Int = when ((error as? CloudRuleException)?.error) {
    CloudRuleError.NetworkError -> R.string.cloud_error_network
    CloudRuleError.ParseFailed -> R.string.cloud_error_parse_failed
    CloudRuleError.DownloadFailed, CloudRuleError.MissingDownloadUrl -> R.string.cloud_error_download_failed
    CloudRuleError.LoadFailed, null -> R.string.cloud_load_failed
}
