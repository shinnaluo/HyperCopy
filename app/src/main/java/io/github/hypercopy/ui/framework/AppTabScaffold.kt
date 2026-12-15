package io.github.hypercopy.ui.framework

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState

/**
 * 底部三个 tab 的统一骨架：大标题 + 可折叠滚动 + 可选右侧操作。
 *
 * 这段 Scaffold / TopAppBar / 滚动行为原来在首页、规则、设置里各抄一遍，
 * 改标题栏要改三处，还容易出现某个 tab 漏改（比如只有一处加了 actions）。
 * 和二级页的 [SecondaryPageScaffold] 保持同一套参数形状，两边的标题栏不会长歪。
 *
 * content 拿到内容内边距，以及已经接好折叠动画的 Modifier——页面把它挂在根容器上即可。
 */
@Composable
internal fun AppTabScaffold(
    titleRes: Int,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues, Modifier) -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    Scaffold(
        topBar = {
            TopAppBar(
                title = stringResource(titleRes),
                largeTitle = stringResource(titleRes),
                scrollBehavior = scrollBehavior,
                actions = actions,
            )
        },
        contentWindowInsets = WindowInsets.statusBars,
    ) { paddingValues ->
        content(paddingValues, Modifier.nestedScroll(scrollBehavior.nestedScrollConnection))
    }
}