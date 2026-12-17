package io.github.hypercopy.ui.framework

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.extended.Home
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.extended.Settings
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 底部 Dock 与页面底色：从 AppScreen 里拆出来的纯展示部分，不依赖页面状态。 */

internal enum class Tab(val icon: androidx.compose.ui.graphics.vector.ImageVector, val labelRes: Int) {
    Home(MiuixIcons.Home, R.string.tab_home),
    // 云规则不是独立 Tab 了，改成规则页里的一个分区（分类胶囊里的「云规则」）
    Rules(MiuixIcons.ListView, R.string.tab_rules),
    Settings(MiuixIcons.Settings, R.string.tab_settings),
}

/** 底部 Dock 的三个高频入口。 */
internal val DockTabs = listOf(Tab.Home, Tab.Rules, Tab.Settings)

/** 悬浮玻璃底栏：半透明渐变 + 高光描边 + 投影，内容从它下面穿过去。 */
@Composable
internal fun FloatingDock(
    tabs: List<Tab>,
    selectedTab: Tab,
    onTabClick: (Tab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val dark = isSystemInDarkTheme()
    val scheme = MiuixTheme.colorScheme
    // 玻璃层太透，滚动时列表文字会与 Tab 标签叠印，观感很脏。
    // 保留一点渐变质感，但把不透明度拉到接近实底。
    val glassTop = if (dark) Color(0xFF303033).copy(alpha = 0.94f) else Color.White.copy(alpha = 0.96f)
    val glassBottom = if (dark) Color(0xFF161618).copy(alpha = 0.98f) else Color(0xFFF4F4F8).copy(alpha = 0.99f)
    val borderTop = if (dark) Color.White.copy(alpha = 0.20f) else Color.White.copy(alpha = 0.80f)
    val borderBottom = if (dark) Color.White.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.22f)
    val shape = RoundedCornerShape(DockCornerRadius)

    Row(
        modifier = modifier
            .padding(start = SpacingLg, end = SpacingLg, top = SpacingSm, bottom = SpacingMd)
            .fillMaxWidth()
            .height(DockHeight)
            .shadow(
                elevation = DockElevation,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = 0.14f),
                spotColor = Color.Black.copy(alpha = 0.20f),
            )
            .clip(shape)
            .background(Brush.verticalGradient(listOf(glassTop, glassBottom)))
            .border(HairlineWidth, Brush.verticalGradient(listOf(borderTop, borderBottom)), shape)
            .padding(horizontal = SpacingSm, vertical = DockVerticalInset),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEach { tab ->
            val selected = tab == selectedTab
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(DockTabCornerRadius))
                    .background(if (selected) scheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                    .clickable(role = Role.Tab) { onTabClick(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = null,
                    tint = if (selected) scheme.primary else scheme.onSurfaceVariantSummary,
                    modifier = Modifier.size(IconSizeMd),
                )
                Text(
                    text = stringResource(tab.labelRes),
                    fontSize = TabLabelSize,
                    fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                    color = if (selected) scheme.primary else scheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(top = SpacingXxs),
                )
            }
        }
    }
}

@Composable
fun appBackground(colorMode: AppColorMode = AppColorMode.System): Color {
    val dark = when (colorMode) {
        AppColorMode.System -> isSystemInDarkTheme()
        AppColorMode.Dark -> true
        AppColorMode.Light -> false
    }
    return if (dark) Color(0xFF101010) else Color(0xFFF5F5F7)
}
