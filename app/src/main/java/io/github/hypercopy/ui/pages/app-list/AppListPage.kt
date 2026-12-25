package io.github.hypercopy.ui.pages.applist

import android.content.Intent
import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import io.github.hypercopy.R
import io.github.hypercopy.ui.components.LoadingPage
import io.github.hypercopy.ui.components.HyperSearchBar
import io.github.hypercopy.ui.components.PackageIcon
import io.github.hypercopy.ui.framework.AppIconSize
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.ListRowVerticalPadding
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingXxs
import io.github.hypercopy.ui.framework.pageContentPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.unit.Dp

@Composable
fun AppListPage(
    modifier: Modifier = Modifier,
    selectedPackages: Set<String>,
    onPackageCheckedChange: (String, Boolean) -> Unit,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = PageBottomInset,
) {
    val context = LocalContext.current.applicationContext
    var searchQuery by remember { mutableStateOf("") }
    var apps by remember { mutableStateOf(emptyList<InstalledApp>()) }
    var isLoading by remember { mutableStateOf(true) }
    // 已启用的置顶（组内仍按名称）：名单动辄几百个应用，勾完还要往下翻三大页才能在原位置
    // 找到它有没有生效。搜索时同样先排已选中的，方便在同一屏里核对自己打开的那几个。
    val filteredApps by remember(apps, searchQuery, selectedPackages) {
        derivedStateOf {
            val query = searchQuery.trim()
            val matches = if (query.isEmpty()) {
                apps
            } else {
                apps.filter {
                    it.label.contains(query, ignoreCase = true) ||
                        it.packageName.contains(query, ignoreCase = true)
                }
            }
            AppListOrder.bySelection(
                items = matches,
                isSelected = { it.packageName in selectedPackages },
                label = { it.label },
            )
        }
    }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) { loadInstalledApps(context.packageManager) }
        isLoading = false
    }

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = modifier.fillMaxSize(),
            contentPadding = pageContentPadding(top = topContentPadding, bottom = bottomContentPadding),
            verticalArrangement = Arrangement.spacedBy(SpacingMd),
        ) {
            item {
                HyperSearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    label = stringResource(R.string.app_list_search_hint),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            if (!isLoading) {
                items(filteredApps, key = { it.packageName }) { app ->
                    AppListItem(
                        app = app,
                        checked = app.packageName in selectedPackages,
                        onCheckedChange = { onPackageCheckedChange(app.packageName, it) },
                    )
                }
            }
        }

        if (isLoading) {
            LoadingPage()
        }
    }
}

@Composable
private fun AppListItem(app: InstalledApp, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Card {
        Row(
            modifier = Modifier.fillMaxWidth().padding(AppListItemMargin),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PackageIcon(packageName = app.packageName, modifier = Modifier.size(AppIconSize))
            Column(modifier = Modifier.padding(start = SpacingMd).weight(1f)) {
                Text(text = app.label, style = MiuixTheme.textStyles.headline1)
                Text(
                    text = app.packageName,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = SpacingXxs),
                )
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

private fun loadInstalledApps(packageManager: PackageManager): List<InstalledApp> {
    val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    // minSdk 33：只留带 flags 的重载
    val activities = packageManager.queryIntentActivities(launcherIntent, PackageManager.ResolveInfoFlags.of(0))
    return activities
        .filter { it.activityInfo?.packageName?.isNotBlank() == true }
        .distinctBy { it.activityInfo.packageName }
        .map {
            InstalledApp(
                label = it.loadLabel(packageManager).toString(),
                packageName = it.activityInfo.packageName,
            )
        }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, InstalledApp::label))
}

private data class InstalledApp(val label: String, val packageName: String)

// 和其它列表行对齐：应用选择列表以前是 18/12，比设置页往右 4dp
private val AppListItemMargin = PaddingValues(horizontal = CardInnerPadding, vertical = ListRowVerticalPadding)
