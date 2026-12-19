package io.github.hypercopy.ui.pages.themesettings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.ui.components.SettingsIcon
import io.github.hypercopy.ui.components.SettingsItemMargin
import io.github.hypercopy.ui.framework.AppColorMode
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.icon.extended.Tune
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import androidx.compose.ui.unit.Dp

/** 主题设置：标题交给 TopAppBar，页面本身只有一张卡，和设置页保持同一套分组语法。 */
@Composable
fun ThemeSettingsPage(
    colorMode: AppColorMode,
    onColorModeChange: (AppColorMode) -> Unit,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = 16.dp,
    modifier: Modifier = Modifier,
) {
    val colorModeOptions = colorModeOptions()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = PagePadding,
            top = topContentPadding,
            end = PagePadding,
            bottom = bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(SpacingMd),
    ) {
        item {
            Card {
                OverlayDropdownPreference(
                    title = stringResource(R.string.theme_summary),
                    summary = stringResource(R.string.color_mode_summary),
                    items = colorModeOptions.map { it.label },
                    selectedIndex = colorModeOptions.indexOfFirst { it.value == colorMode }.coerceAtLeast(0),
                    startAction = { SettingsIcon(imageVector = MiuixIcons.Tune) },
                    insideMargin = SettingsItemMargin,
                    onSelectedIndexChange = { onColorModeChange(colorModeOptions[it].value) },
                )
            }
        }
    }
}

private data class ColorModeOption(val label: String, val value: AppColorMode)

@Composable
private fun colorModeOptions() = listOf(
    ColorModeOption(stringResource(R.string.color_mode_system), AppColorMode.System),
    ColorModeOption(stringResource(R.string.color_mode_dark), AppColorMode.Dark),
    ColorModeOption(stringResource(R.string.color_mode_light), AppColorMode.Light),
)
