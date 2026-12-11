package io.github.hypercopy.ui.components

import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.AppIconSizeSmall
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.DialogListMaxHeight
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.window.WindowDialog

internal data class PickableApp(
    val label: String,
    val packageName: String,
    val isSystem: Boolean,
)

/** 读取可启动应用列表，供「选择跳转应用」使用。 */
internal fun loadPickableApps(packageManager: PackageManager): List<PickableApp> {
    val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val activities = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        packageManager.queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(0))
    } else {
        @Suppress("DEPRECATION")
        packageManager.queryIntentActivities(launcher, 0)
    }
    return activities
        .filter { it.activityInfo?.packageName?.isNotBlank() == true }
        .distinctBy { it.activityInfo.packageName }
        .map { info ->
            val appInfo = info.activityInfo.applicationInfo
            PickableApp(
                label = runCatching { info.loadLabel(packageManager).toString() }
                    .getOrDefault(info.activityInfo.packageName),
                packageName = info.activityInfo.packageName,
                isSystem = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            )
        }
        .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, PickableApp::label))
}

/**
 * 「选择跳转应用」对话框：从已安装应用里挑包名，避免手输 com.xxx 出错。
 * 只在 show 为真时加载列表，选中后立即回调包名。
 */
@Composable
internal fun PackagePickerDialog(
    show: Boolean,
    title: String,
    onDismissRequest: () -> Unit,
    onPick: (String) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    var apps by remember { mutableStateOf(emptyList<PickableApp>()) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(show) {
        if (show && apps.isEmpty()) {
            apps = withContext(Dispatchers.IO) { loadPickableApps(context.packageManager) }
        }
    }

    val keyword = query.trim()
    val filtered = if (keyword.isEmpty()) {
        apps
    } else {
        apps.filter { it.label.contains(keyword, true) || it.packageName.contains(keyword, true) }
    }

    WindowDialog(
        title = title,
        summary = "",
        show = show,
        onDismissRequest = onDismissRequest,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpacingMd)) {
            HyperSearchBar(
                query = query,
                onQueryChange = { query = it },
                label = stringResource(R.string.app_list_search_hint),
                modifier = Modifier.fillMaxWidth(),
            )
            if (apps.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = DialogListMaxHeight),
                    verticalArrangement = Arrangement.spacedBy(SpacingSm),
                ) {
                    if (keyword.isNotEmpty()) {
                        item(key = "__manual__") {
                            Card(modifier = Modifier.fillMaxWidth().clickable { onPick(keyword) }) {
                                Row(
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = CardInnerPadding, vertical = SpacingMd),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    PackageIcon(packageName = keyword, modifier = Modifier.size(AppIconSizeSmall))
                                    Column(modifier = Modifier.padding(start = SpacingMd).weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.rule_package_picker_use_manual, keyword),
                                            style = MiuixTheme.textStyles.headline1,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = stringResource(R.string.rule_package_picker_manual_hint),
                                            style = MiuixTheme.textStyles.body2,
                                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    items(filtered, key = { it.packageName }) { app ->
                        Card(modifier = Modifier.fillMaxWidth().clickable { onPick(app.packageName) }) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = CardInnerPadding, vertical = SpacingMd),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                PackageIcon(packageName = app.packageName, modifier = Modifier.size(AppIconSizeSmall))
                                Column(modifier = Modifier.padding(start = SpacingMd).weight(1f)) {
                                    Text(
                                        text = app.label,
                                        style = MiuixTheme.textStyles.headline1,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = app.packageName,
                                        style = MiuixTheme.textStyles.body2,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
