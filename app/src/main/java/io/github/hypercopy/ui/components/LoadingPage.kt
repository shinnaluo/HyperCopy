package io.github.hypercopy.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.DialogLoadingPlaceholderHeight
import io.github.hypercopy.ui.framework.SpacingSm
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 整页加载态的唯一形态：居中一个进度圈，需要时带一句说明。
 *
 * 以前六个页面各写一份：有的在 `Box` 里 `align(Center)`、有的 `fillMaxSize` + `padding(top=...)`、
 * 有的还多包一层 `Column` 顺手加句话，进不同页面的「正在读」看起来都不太一样。
 * 和 [EmptyPage] 一样，这里收成一处，页面里别再手写进度圈。
 *
 * [label] 只在「等的东西能说清、而且可能等上几秒」时才给（比如云端规则列表）；
 * 本地读盘那种一闪而过的场景留空，加一行字反而会闪。
 */
@Composable
fun LoadingPage(
    modifier: Modifier = Modifier,
    label: String? = null,
) {
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (label == null) {
            CircularProgressIndicator()
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(SpacingSm),
            ) {
                CircularProgressIndicator()
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

/**
 * 弹窗里「列表还没读出来」的占位：和列表同宽的一条，中间一个进度圈。
 *
 * 两个选择器弹窗（选跳转应用 / 选直达界面）以前各写一遍
 * `Box(Modifier.fillMaxWidth().height(200.dp)) { CircularProgressIndicator() }`——
 * 高度是就地的一个裸数值，画法也和 [LoadingPage] 分开长。现在收成一处，
 * 高度走 [DialogLoadingPlaceholderHeight]。
 */
@Composable
fun DialogLoadingPlaceholder() {
    Box(
        modifier = Modifier.fillMaxWidth().height(DialogLoadingPlaceholderHeight),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

/** 云端规则列表那种「等网络」的加载态：进度圈 + 一句「加载中」。 */
@Composable
fun LoadingPageWithDefaultLabel(modifier: Modifier = Modifier) {
    LoadingPage(modifier = modifier, label = stringResource(R.string.cloud_loading))
}
