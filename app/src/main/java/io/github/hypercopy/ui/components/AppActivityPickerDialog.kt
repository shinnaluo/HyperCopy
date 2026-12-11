package io.github.hypercopy.ui.components

import android.content.Intent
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

internal data class PickableActivity(
    val label: String,
    val className: String,
    val isLauncher: Boolean,
)

/**
 * 列出某个应用里「外部可以启动」的界面。
 *
 * 只收 exported 的 Activity：没导出的组件别的应用根本拉不起来，列出来只会误导。
 * 桌面入口（launcher）排最前，因为它是所有 App 唯一的公共入口。
 */
internal fun loadPickableActivities(packageManager: PackageManager, packageName: String): List<PickableActivity> {
    if (packageName.isBlank()) return emptyList()
    val info = runCatching { packageManager.getPackageInfo(packageName, PackageManager.GET_ACTIVITIES) }.getOrNull()
        ?: return emptyList()
    val launcherNames = runCatching {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(packageName)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, 0)
        }
        resolved.mapNotNull { it.activityInfo?.name }.toSet()
    }.getOrDefault(emptySet())
    return info.activities.orEmpty()
        .asSequence()
        .filter { it.exported || it.name in launcherNames }
        .map { activity ->
            PickableActivity(
                label = runCatching { activity.loadLabel(packageManager).toString() }
                    .getOrDefault("")
                    .ifBlank { activity.name.substringAfterLast('.') },
                className = activity.name,
                isLauncher = activity.name in launcherNames,
            )
        }
        .distinctBy { it.className }
        .sortedWith(compareByDescending<PickableActivity> { it.isLauncher }.thenBy { it.label })
        .toList()
}

/**
 * 「选择直达界面」：只在 show 为真时读一次包内 Activity 列表。
 * 选中回调类名，选「应用默认入口」回调空串。
 */
@Composable
internal fun ActivityPickerDialog(
    show: Boolean,
    packageName: String,
    selectedClassName: String,
    onDismissRequest: () -> Unit,
    onPick: (String) -> Unit,
) {
    val context = LocalContext.current.applicationContext
    var activities by remember(packageName) { mutableStateOf(emptyList<PickableActivity>()) }
    var loaded by remember(packageName) { mutableStateOf(false) }
    var query by remember(packageName) { mutableStateOf("") }

    LaunchedEffect(show, packageName) {
        if (show && !loaded) {
            activities = withContext(Dispatchers.IO) { loadPickableActivities(context.packageManager, packageName) }
            loaded = true
        }
    }

    val keyword = query.trim()
    val filtered = if (keyword.isEmpty()) {
        activities
    } else {
        activities.filter { it.label.contains(keyword, true) || it.className.contains(keyword, true) }
    }

    WindowDialog(
        title = stringResource(R.string.activity_picker_title),
        summary = "",
        show = show,
        onDismissRequest = onDismissRequest,
    ) {
        Column(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(SpacingMd)) {
            HyperSearchBar(
                query = query,
                onQueryChange = { query = it },
                label = stringResource(R.string.activity_picker_search_hint),
                modifier = Modifier.fillMaxWidth(),
            )
            if (!loaded) {
                Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = DialogListMaxHeight),
                    verticalArrangement = Arrangement.spacedBy(SpacingSm),
                ) {
                    item(key = "__default__") {
                        ActivityRow(
                            title = stringResource(R.string.activity_picker_default_option),
                            subtitle = packageName,
                            badge = null,
                            selected = selectedClassName.isBlank(),
                            onClick = { onPick("") },
                        )
                    }
                    items(filtered, key = { it.className }) { activity ->
                        ActivityRow(
                            title = activity.label,
                            subtitle = activity.className,
                            badge = if (activity.isLauncher) stringResource(R.string.activity_picker_launcher_badge) else null,
                            selected = activity.className == selectedClassName,
                            onClick = { onPick(activity.className) },
                        )
                    }
                    if (filtered.isEmpty()) {
                        item(key = "__empty__") {
                            Text(
                                text = stringResource(R.string.activity_picker_empty),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.fillMaxWidth().padding(vertical = SpacingSm),
                            )
                        }
                    }
                    // 只导出首页的应用（多数网盘就是这样）以前只显示一行「入口」，用户会以为
                    // 是自己没找到云下载那一项。这里把话说透：不是没找到，是应用没开放。
                    if (loaded && activities.isNotEmpty() && activities.none { !it.isLauncher }) {
                        item(key = "__no_deeplink__") {
                            Text(
                                text = stringResource(R.string.activity_picker_no_deeplink),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.fillMaxWidth().padding(vertical = SpacingSm),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ActivityRow(
    title: String,
    subtitle: String,
    badge: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = CardInnerPadding, vertical = SpacingMd),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (selected) "✓ $title" else title,
                    style = MiuixTheme.textStyles.headline1,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (selected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = subtitle,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (badge != null) {
                Text(
                    text = badge,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = SpacingSm),
                )
            }
        }
    }
}
