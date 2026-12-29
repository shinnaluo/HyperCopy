package io.github.hypercopy.ui.activities

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import io.github.hypercopy.R
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.link.LinkInterceptExclusions
import io.github.hypercopy.link.LinkInterceptSync
import io.github.hypercopy.ui.components.LoadingPage
import io.github.hypercopy.ui.components.SettingsActionWithArrow
import io.github.hypercopy.ui.components.SettingsRow
import io.github.hypercopy.ui.components.SmsCodeTextDialog
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PageTopInset
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.pageContentPadding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.extended.Blocklist

/**
 * 「点链接拦截」的按应用排除项。
 *
 * 只列已经在拦截名单里的 App：名单外的 App 本来就不接管，给它配排除项没有意义。
 * 每个 App 一组域名/关键词，命中就在这个 App 里放行，让它自己打开——复制那条路不受影响。
 */
class LinkInterceptExclusionsActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HyperCopyTheme(registryOwner = this@LinkInterceptExclusionsActivity) {
                SecondaryPageScaffold(
                    title = stringResource(R.string.link_intercept_exclusions),
                    onBack = ::finish,
                ) { paddingValues, scrollModifier ->
                    ExclusionsPage(
                        modifier = scrollModifier,
                        topPadding = paddingValues.calculateTopPadding() + PageTopInset,
                        bottomPadding = paddingValues.calculateBottomPadding() + PageBottomInset,
                        onSaved = { packageName, patterns ->
                            val repository = SettingsRepository(applicationContext)
                            val updated = repository.readLinkInterceptExclusions().toMutableMap()
                            if (patterns.isEmpty()) updated.remove(packageName) else updated[packageName] = patterns
                            repository.persistLinkInterceptExclusions(updated)
                            // 落盘即推给 hook：不然要等下一次冷启动才生效
                            LinkInterceptSync.sync(applicationContext)
                            updated
                        },
                    )
                }
            }
        }
    }

    companion object {
        fun intent(context: Context): Intent =
            Intent(context, LinkInterceptExclusionsActivity::class.java)
    }
}

/** 页面上的一行：哪个 App、已经排除了几条。 */
private data class ExclusionEntry(val packageName: String, val label: String, val patterns: List<String>)

@Composable
private fun ExclusionsPage(
    modifier: Modifier,
    topPadding: Dp,
    bottomPadding: Dp,
    onSaved: (String, List<String>) -> Map<String, List<String>>,
) {
    val context = androidx.compose.ui.platform.LocalContext.current.applicationContext
    var entries by remember { mutableStateOf<List<ExclusionEntry>?>(null) }
    var editing by remember { mutableStateOf<ExclusionEntry?>(null) }

    LaunchedEffect(Unit) {
        entries = withContext(Dispatchers.IO) {
            val repository = SettingsRepository(context)
            val exclusions = repository.readLinkInterceptExclusions()
            repository.readLinkInterceptPackages()
                .map { packageName ->
                    ExclusionEntry(packageName, labelOf(context, packageName), exclusions[packageName].orEmpty())
                }
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, ExclusionEntry::label))
        }
    }

    val current = entries
    if (current == null) {
        LoadingPage(modifier = modifier)
        return
    }

    LazyColumn(
        modifier = modifier,
        contentPadding = pageContentPadding(topPadding, bottomPadding),
        verticalArrangement = Arrangement.spacedBy(SpacingMd),
    ) {
        if (current.isEmpty()) {
            item {
                Card {
                    // 空态是纯提示，不可点：别挂箭头，免得点下去没反应
                    SettingsRow(
                        icon = MiuixIcons.Blocklist,
                        title = stringResource(R.string.link_intercept_exclusions_empty),
                        summary = stringResource(R.string.link_intercept_exclusions_empty_summary),
                    )
                }
            }
        } else {
            items(current, key = { it.packageName }) { entry ->
                Card {
                    SettingsActionWithArrow(
                        icon = MiuixIcons.Blocklist,
                        title = entry.label,
                        summary = if (entry.patterns.isEmpty()) {
                            stringResource(R.string.link_intercept_exclusions_none)
                        } else {
                            stringResource(R.string.link_intercept_exclusions_count, entry.patterns.size)
                        },
                        onClick = { editing = entry },
                    )
                }
            }
        }
    }

    val target = editing
    SmsCodeTextDialog(
        show = target != null,
        title = target?.label.orEmpty(),
        summary = stringResource(R.string.link_intercept_exclusions_hint),
        initial = LinkInterceptExclusions.format(target?.patterns.orEmpty()),
        placeholder = stringResource(R.string.link_intercept_exclusions_placeholder),
        singleLine = false,
        onDismissRequest = { editing = null },
        onSave = { text ->
            val packageName = target?.packageName
            editing = null
            if (packageName != null) {
                val patterns = LinkInterceptExclusions.parse(text)
                entries = onSaved(packageName, patterns).let { saved ->
                    current.map { entry ->
                        if (entry.packageName == packageName) entry.copy(patterns = saved[packageName].orEmpty()) else entry
                    }
                }
            }
        },
    )
}

/** 取应用名；取不到（已卸载 / 分身）就退回包名，别让这一行空着。 */
private fun labelOf(context: Context, packageName: String): String = runCatching {
    val info = context.packageManager.getApplicationInfo(
        packageName,
        PackageManager.ApplicationInfoFlags.of(0),
    )
    context.packageManager.getApplicationLabel(info).toString()
}.getOrDefault(packageName)
