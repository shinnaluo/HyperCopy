package io.github.hypercopy.ui.framework

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.Composable
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.icon.extended.Back
import top.yukonga.miuix.kmp.icon.MiuixIcons

/**
 * 二级页面的统一标题栏：大标题 + 左侧返回 + 可选右侧操作。
 *
 * 规则编辑、规则浏览这两个页面原来是自绘的一行「返回按钮 + 粗标题」，既没有大标题折叠，
 * 返回键大小也和其它页的 48dp 触摸区不一样；同一个 App 里二级页面就出现了两种标题形态。
 *
 * content 拿到的两个参数：内容内边距，以及已经接好折叠动画的 Modifier，页面把它挂在
 * 根容器上即可（`LazyColumn(modifier = scrollModifier)`）。
 *
 * 这个 Modifier 里还带了一层导航栏避让：targetSdk 35 起窗口被强制边到边，而二级页没有
 * `AppScreen` 那层吃掉 `WindowInsets.navigationBars` 的 Scaffold，只剩各页自己加的 16dp
 * 底部留白。三键导航（导航条 48dp）时最后一行会压在导航条底下。让位放在这里，九个二级页
 * 一起生效，也不用每个页面各记一遍。
 */
@Composable
fun SecondaryPageScaffold(
    title: String,
    onBack: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
    content: @Composable (PaddingValues, Modifier) -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior(rememberTopAppBarState())
    Scaffold(
        topBar = {
            TopAppBar(
                title = title,
                largeTitle = title,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(imageVector = MiuixIcons.Back, contentDescription = stringResource(R.string.action_back))
                    }
                },
                actions = actions,
            )
        },
        contentWindowInsets = WindowInsets.statusBars,
    ) { paddingValues ->
        content(
            paddingValues,
            Modifier
                .nestedScroll(scrollBehavior.nestedScrollConnection)
                .navigationBarsPadding(),
        )
    }
}
