package io.github.hypercopy.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.Config
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.framework.PageTopInset
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.pages.applist.AppListPage
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.icon.extended.ListView
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.overlay.OverlayCascadingListPopup
import io.github.hypercopy.ui.framework.IconSizeSm

class AppListActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val settingsRepository = remember { SettingsRepository(applicationContext) }
            var appListWorkMode by remember { mutableStateOf(settingsRepository.readAppListWorkMode()) }
            var ignoreJumpApp by remember { mutableStateOf(settingsRepository.readIgnoreJumpApp()) }
            var appListPackages by remember { mutableStateOf(settingsRepository.readAppListPackages()) }
            var showMenuPopup by remember { mutableStateOf(false) }
            val workModeOptions = listOf(
                stringResource(R.string.app_list_whitelist) to Config.APP_LIST_WORK_MODE_WHITELIST,
                stringResource(R.string.app_list_blacklist) to Config.APP_LIST_WORK_MODE_BLACKLIST,
            )
            val menuEntries = listOf(
                DropdownEntry(
                    items = listOf(
                        DropdownItem(
                            text = stringResource(R.string.home_work_mode),
                            children = workModeOptions.map { (label, value) ->
                                DropdownItem(
                                    text = label,
                                    selected = appListWorkMode == value,
                                    onClick = {
                                        showMenuPopup = false
                                        appListWorkMode = value
                                        settingsRepository.persistAppListWorkMode(value)
                                    },
                                )
                            },
                        ),
                        DropdownItem(
                            text = stringResource(R.string.app_list_ignore_jump),
                            selected = ignoreJumpApp,
                            onClick = {
                                showMenuPopup = false
                                ignoreJumpApp = !ignoreJumpApp
                                settingsRepository.persistIgnoreJumpApp(ignoreJumpApp)
                            },
                        ),
                    ),
                ),
            )

            HyperCopyTheme(registryOwner = this@AppListActivity) {
                SecondaryPageScaffold(
                    title = stringResource(R.string.app_list),
                    onBack = ::finish,
                    actions = {
                        Box {
                            IconButton(onClick = { showMenuPopup = true }) {
                                Icon(
                                    imageVector = MiuixIcons.ListView,
                                    contentDescription = stringResource(R.string.app_list_menu_options),
                                    modifier = Modifier.size(IconSizeSm),
                                )
                            }
                            OverlayCascadingListPopup(
                                show = showMenuPopup,
                                entries = menuEntries,
                                onDismissRequest = { showMenuPopup = false },
                            )
                        }
                    },
                ) { paddingValues, scrollModifier ->
                    AppListPage(
                        modifier = scrollModifier,
                        selectedPackages = appListPackages,
                        onPackageCheckedChange = { packageName, checked ->
                            val updatedPackages = if (checked) {
                                appListPackages + packageName
                            } else {
                                appListPackages - packageName
                            }
                            appListPackages = updatedPackages
                            settingsRepository.persistAppListPackages(updatedPackages)
                        },
                        topContentPadding = paddingValues.calculateTopPadding() + PageTopInset,
                        bottomContentPadding = paddingValues.calculateBottomPadding() + 16.dp,
                    )
                }
            }
        }
    }
}
