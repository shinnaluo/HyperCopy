package io.github.hypercopy.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingXs
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 空态的唯一形态：居中标题 + 一行说明。
 *
 * 以前每个页面自己拼一句灰字，留白 16/12 混着来；现在统一走这里，
 * 页面里就不要再手写「没有记录」这种空态了。
 */
@Composable
fun EmptyPage(
    title: String,
    summary: String = "",
    modifier: Modifier = Modifier,
    /** 空态里那颗唯一能做的按钮；不给就是纯告知。 */
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = PagePadding, vertical = PagePadding),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        EmptyTextBlock(
            title = title,
            summary = summary,
            center = true,
            actionLabel = actionLabel,
            onAction = onAction,
        )
    }
}

/**
 * 空态的两行文字：标题 + 一句说明。
 *
 * 页面级空态（居中撑满）和列表里的空卡片共用这一段排版，字号和说明色就不会两处不一样。
 */
@Composable
fun EmptyTextBlock(
    title: String,
    summary: String,
    center: Boolean = false,
    /** 空态里那一句「下一步能干什么」：给了文案就出一个按钮，免得用户被告知「没有」却无处可去。 */
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Text(
        text = title,
        style = MiuixTheme.textStyles.title3,
        textAlign = if (center) TextAlign.Center else TextAlign.Start,
    )
    if (summary.isNotBlank()) {
        Text(
            text = summary,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = if (center) TextAlign.Center else TextAlign.Start,
            modifier = Modifier.padding(top = SpacingXs),
        )
    }
    if (actionLabel != null && onAction != null) {
        // 用主色：空态里的这颗按钮是这一屏唯一能做的事，跟其它确认框的主按钮保持同一档
        TextButton(
            text = actionLabel,
            onClick = onAction,
            modifier = Modifier.padding(top = SpacingXs).fillMaxWidth(),
            colors = ButtonDefaults.textButtonColorsPrimary(),
        )
    }
}
