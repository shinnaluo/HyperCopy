package io.github.hypercopy.ui.pages.rules

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.CloudRule
import io.github.hypercopy.ui.components.HyperSearchBar
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.components.titleRes
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingXs
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 云规则列表本体：条数行、「下载全部」、搜索框、逐条卡片。
 *
 * 抽出来是为了让页面只管状态与下载流程：以前 336 行的 composable 里，状态、网络、
 * 下载簿记和这一整屏 UI 混在一起，改一处文案要滑三百行。
 */
@Composable
internal fun CloudRulesListBody(
    selectedCategory: RulePageCategory,
    filteredRules: List<CloudRule>,
    installState: CloudInstallState,
    downloadingIds: Map<String, Boolean>,
    ignoredIds: Set<String>,
    ignoredCount: Int,
    searchQuery: String,
    onSearchChange: (String) -> Unit,
    onDownloadAll: () -> Unit,
    onDownload: (CloudRule) -> Unit,
    onRemovePack: (CloudRule) -> Unit,
    onRestoreIgnored: () -> Unit,
    bottomContentPadding: Dp,
) {
    // 只能一条条点的时候，换机或初次导入要重复几百次；「有更新」也算待办，
    // 否则按钮会一直显示 0 却还有活没干
    // 每条的状态只算一次：列表一屏几十条，逐条在组合里拼 stableId 没有意义
    val views = remember(filteredRules, installState) {
        filteredRules.associate { it.fileName to it.view(installState) }
    }
    val pendingCount by remember(views) {
        derivedStateOf { views.values.count { it.pending } }
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = PagePadding,
            top = SpacingXs,
            end = PagePadding,
            bottom = bottomContentPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(SpacingSm),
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
                if (pendingCount > 0) {
                    TextButton(
                        text = stringResource(R.string.cloud_download_all, pendingCount),
                        onClick = onDownloadAll,
                        enabled = downloadingIds.values.none { it },
                    )
                }
            }
        }
        item {
            HyperSearchBar(
                query = searchQuery,
                onQueryChange = onSearchChange,
                label = stringResource(
                    if (selectedCategory == RulePageCategory.Sms) {
                        R.string.cloud_sms_search_hint
                    } else {
                        R.string.app_list_search_hint
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        // 有「删过但云上还有」的条目时说一句，否则用户会以为「下载全部」漏装了
        if (ignoredCount > 0) {
            item {
                CloudIgnoredHintCard(count = ignoredCount, onRestore = onRestoreIgnored)
            }
        }
        if (filteredRules.isEmpty()) {
            item {
                CloudRulesEmptyCard(
                    isSearching = searchQuery.isNotBlank(),
                    isSms = selectedCategory == RulePageCategory.Sms,
                )
            }
        } else {
            items(filteredRules, key = { it.fileName }) { rule ->
                val view = views[rule.fileName]
                if (rule.isSmsPack()) {
                    CloudSmsPackCard(
                        rule = rule,
                        added = view?.smsPackAdded == true,
                        addedKeywordCount = view?.smsKeywordCount ?: 0,
                        downloading = downloadingIds[rule.fileName] == true,
                        onDownload = { onDownload(rule) },
                        onRemove = { onRemovePack(rule) },
                    )
                } else {
                    CloudRuleCard(
                        rule = rule,
                        downloaded = view?.installed == true,
                        outdated = view?.outdated == true,
                        disabledLocally = view?.disabledLocally == true,
                        ignored = rule.stableId() in ignoredIds,
                        downloading = downloadingIds[rule.fileName] == true,
                        onDownload = { onDownload(rule) },
                    )
                }
            }
        }
    }
}