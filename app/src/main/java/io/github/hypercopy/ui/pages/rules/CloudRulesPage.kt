package io.github.hypercopy.ui.pages.rules

import android.content.pm.PackageManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.Config
import io.github.hypercopy.data.rules.CloudRule
import io.github.hypercopy.data.rules.CloudRuleException
import io.github.hypercopy.data.rules.CloudRulesRepository
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.ui.components.EmptyTextBlock
import io.github.hypercopy.ui.components.HyperSearchBar
import io.github.hypercopy.ui.components.PackageIcon
import io.github.hypercopy.ui.components.CategoryChip
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.components.SettingsRow
import io.github.hypercopy.ui.components.folderName
import io.github.hypercopy.ui.components.titleRes
import io.github.hypercopy.ui.components.SmallIconButton
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.StatusColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.basic.Check
import top.yukonga.miuix.kmp.icon.extended.Download
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
fun CloudRulesPage(
    modifier: Modifier = Modifier,
    topContentPadding: Dp = 12.dp,
    bottomContentPadding: Dp = 16.dp,
    showInstalledOnly: Boolean = false,
    cloudSource: String = Config.CLOUD_SOURCE_ACCELERATED,
    refreshTrigger: Int = 0,
    downloadInstalledTrigger: Int = 0,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsRepository = remember { SettingsRepository(context.applicationContext) }
    val cloudRepository = remember(cloudSource) { CloudRulesRepository(cloudSource) }
    val localRepository = remember { RuleRepository(context.applicationContext) }

    var selectedCategory by remember { mutableStateOf(RulePageCategory.Link) }
    var searchQuery by remember { mutableStateOf("") }
    var cloudRules by remember { mutableStateOf<List<CloudRule>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var downloadedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var installedPackageNames by remember { mutableStateOf<Set<String>>(emptySet()) }
    val rulesCache = remember { mutableStateMapOf<RulePageCategory, List<CloudRule>>() }
    val downloadingIds = remember { mutableStateMapOf<String, Boolean>() }

    fun refreshDownloadedIds() {
        downloadedIds = localRepository.readRules().map { it.id }.toSet()
    }

    fun loadRules(category: RulePageCategory, forceRefresh: Boolean = false, showSuccessToast: Boolean = false) {
        if (!forceRefresh) {
            rulesCache[category]?.let {
                cloudRules = it
                error = null
                refreshDownloadedIds()
                return
            }
        }
        scope.launch {
            loading = true
            error = null
            if (!forceRefresh) cloudRules = emptyList()
            runCatching { cloudRepository.listRules(category.folderName()) }
                .onSuccess {
                    rulesCache[category] = it
                    cloudRules = it
                    if (showSuccessToast) {
                        context.toast(R.string.cloud_toast_refresh_success)
                    }
                }
                .onFailure { error = (it as? CloudRuleException)?.message ?: context.getString(R.string.cloud_load_failed) }
            loading = false
            refreshDownloadedIds()
        }
    }

    /** 一次点全都要下载的入口：已安装的全下，或者当前筛出来的这一屏全下。 */
    fun downloadBatch(candidates: List<CloudRule>) {
        val rules = candidates.filter { it.stableId() !in downloadedIds && downloadingIds[it.fileName] != true }
        if (rules.isEmpty()) {
            context.toast(R.string.cloud_toast_no_installed_rules_to_download)
            return
        }
        scope.launch {
            var successCount = 0
            rules.forEach { rule ->
                downloadingIds[rule.fileName] = true
                runCatching { cloudRepository.downloadRule(rule) }
                    .onSuccess { config ->
                        // 和规则包导入共用一套判定：同一条规则换个来源下载不会再变成两份
                        if (localRepository.mergeRule(config)) successCount++
                    }
                downloadingIds[rule.fileName] = false
            }
            refreshDownloadedIds()
            context.toast(context.getString(R.string.cloud_toast_batch_added, successCount))
        }
    }

    fun downloadInstalledRules() {
        val installedRules = cloudRules.filter { it.packageName in installedPackageNames }
        downloadBatch(installedRules)
    }

    LaunchedEffect(selectedCategory) { loadRules(selectedCategory) }
    LaunchedEffect(Unit) {
        installedPackageNames = withContext(Dispatchers.IO) {
            val packageManager = context.packageManager
            packageManager.getInstalledApplications(PackageManager.ApplicationInfoFlags.of(0))
                .map { it.packageName }
                .toSet()
        }
    }

    LaunchedEffect(refreshTrigger) {
        if (refreshTrigger > 0) {
            rulesCache.clear()
            loadRules(selectedCategory, forceRefresh = true, showSuccessToast = true)
        }
    }

    LaunchedEffect(downloadInstalledTrigger) {
        if (downloadInstalledTrigger > 0) {
            downloadInstalledRules()
        }
    }

    val filteredRules by remember(cloudRules, searchQuery, showInstalledOnly, installedPackageNames) {
        derivedStateOf {
            val query = searchQuery.trim()
            cloudRules.filter { rule ->
                val matchesInstalled = !showInstalledOnly || rule.packageName in installedPackageNames
                val matchesQuery = query.isEmpty() ||
                    rule.name.contains(query, ignoreCase = true) ||
                    rule.packageName.contains(query, ignoreCase = true)
                matchesInstalled && matchesQuery
            }
        }
    }

    fun handleDownload(rule: CloudRule) {
        if (downloadingIds[rule.fileName] == true) return
        downloadingIds[rule.fileName] = true
        scope.launch {
            runCatching { cloudRepository.downloadRule(rule) }
                .onSuccess { config ->
                    val written = localRepository.mergeRule(config)
                    refreshDownloadedIds()
                    // 内容没变就不说「已添加」，否则用户会以为多出一条
                    context.toast(
                        if (written) {
                            context.getString(R.string.cloud_toast_added, config.name)
                        } else {
                            context.getString(R.string.cloud_toast_already_present, config.name)
                        },
                    )
                }
                .onFailure {
                    context.toast(context.getString(R.string.cloud_toast_download_failed, (it as? CloudRuleException)?.message ?: it.message))
            }
            downloadingIds[rule.fileName] = false
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        CloudRulesHeader(
            topContentPadding = topContentPadding,
            selectedCategory = selectedCategory,
            onSelected = {
                selectedCategory = it
                searchQuery = ""
            },
        )
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                loading && cloudRules.isEmpty() -> CloudRulesLoading()
                error != null && cloudRules.isEmpty() -> CloudRulesError(
                    message = error!!,
                    onRetry = { loadRules(selectedCategory) },
                    topContentPadding = topContentPadding,
                    bottomContentPadding = bottomContentPadding,
                )

                else -> LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        start = PagePadding,
                        top = 4.dp,
                        end = PagePadding,
                        bottom = bottomContentPadding,
                    ),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.cloud_rules_count,
                                    filteredRules.size,
                                    stringResource(selectedCategory.titleRes()),
                                ),
                                style = MiuixTheme.textStyles.body2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                modifier = Modifier.weight(1f),
                            )
                            // 只能一条条点的时候，换机或初次导入要重复几百次
                            val pending = filteredRules.count { it.stableId() !in downloadedIds }
                            if (pending > 0) {
                                TextButton(
                                    text = stringResource(R.string.cloud_download_all, pending),
                                    onClick = { downloadBatch(filteredRules) },
                                    enabled = downloadingIds.values.none { it },
                                )
                            }
                        }
                    }
                    item {
                        HyperSearchBar(
                            query = searchQuery,
                            onQueryChange = { searchQuery = it },
                            label = stringResource(R.string.app_list_search_hint),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    if (filteredRules.isEmpty()) {
                        item { CloudRulesEmptyCard(isSearching = searchQuery.isNotBlank()) }
                    } else {
                        items(filteredRules, key = { it.fileName }) { rule ->
                            CloudRuleCard(
                                rule = rule,
                                downloaded = rule.stableId() in downloadedIds,
                                downloading = downloadingIds[rule.fileName] == true,
                                onDownload = { handleDownload(rule) },
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun CloudRule.stableId(): String = "cloud_${folder}_${fileNameWithoutExt()}"

@Composable
private fun CloudRulesHeader(
    topContentPadding: Dp,
    selectedCategory: RulePageCategory,
    onSelected: (RulePageCategory) -> Unit,
) {
    // 云规则是规则页的一个分区，分类切换必须和上一层的胶囊行同一种写法。
    // 以前这里用 TabRow，进云规则后同一页上下两套导航语言。
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = PagePadding, top = topContentPadding, end = PagePadding, bottom = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        listOf(RulePageCategory.Link, RulePageCategory.Text).forEach { category ->
            CategoryChip(
                text = stringResource(category.titleRes()),
                selected = selectedCategory == category,
                onClick = { onSelected(category) },
            )
        }
    }
}

@Composable
private fun CloudRulesLoading() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            CircularProgressIndicator()
            Text(
                text = stringResource(R.string.cloud_loading),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

@Composable
private fun CloudRulesError(
    message: String,
    onRetry: () -> Unit,
    topContentPadding: Dp,
    bottomContentPadding: Dp,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = PagePadding,
            top = topContentPadding + 4.dp,
            end = PagePadding,
            bottom = bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Card {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(CardInnerPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(text = stringResource(R.string.cloud_load_failed), style = MiuixTheme.textStyles.title3)
                    Text(
                        text = message,
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    TextButton(
                        text = stringResource(R.string.action_retry),
                        onClick = onRetry,
                        colors = ButtonDefaults.textButtonColorsPrimary(),
                    )
                }
            }
        }
    }
}

@Composable
private fun CloudRulesEmptyCard(isSearching: Boolean) {
    Card {
        Column(
            modifier = Modifier.fillMaxWidth().padding(CardInnerPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EmptyTextBlock(
                title = stringResource(if (isSearching) R.string.cloud_no_match else R.string.cloud_empty),
                summary = if (isSearching) {
                    stringResource(R.string.cloud_no_match_hint)
                } else {
                    stringResource(R.string.cloud_empty_hint)
                },
            )
        }
    }
}

@Composable
private fun CloudRuleCard(
    rule: CloudRule,
    downloaded: Boolean,
    downloading: Boolean,
    onDownload: () -> Unit,
) {
    // 布局直接复用设置页那行：左边图标槽、标题 + 副标题、右侧放操作。
    // 以前这里是自绘 Row 且横距写 16dp，和本地规则卡的 14dp 对不齐。
    Card {
        SettingsRow(
            title = rule.name,
            summary = rule.packageName.ifBlank { stringResource(R.string.cloud_generic_rule) },
            leading = { PackageIcon(packageName = rule.packageName, modifier = Modifier.padding(end = 12.dp)) },
            onClick = if (downloading) null else onDownload,
            trailing = {
                if (downloading) {
                    CircularProgressIndicator(
                        size = 20.dp,
                        strokeWidth = 2.dp,
                    )
                } else {
                    SmallIconButton(
                        icon = if (downloaded) MiuixIcons.Basic.Check else MiuixIcons.Download,
                        contentDescription = stringResource(if (downloaded) R.string.action_update_rule else R.string.action_download_rule),
                        onClick = onDownload,
                        tint = if (downloaded) StatusColors.Success else MiuixTheme.colorScheme.onSurface,
                        backgroundColor = if (downloaded) {
                            StatusColors.Success.copy(alpha = 0.12f)
                        } else {
                            MiuixTheme.colorScheme.primary.copy(alpha = 0.08f)
                        },
                    )
                }
            },
        )
    }
}
