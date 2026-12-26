package io.github.hypercopy.ui.pages.systemlinkdetail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.data.systemlink.SystemLinkApp
import io.github.hypercopy.data.systemlink.SystemLinkDomain
import io.github.hypercopy.data.systemlink.SystemLinkRepository
import io.github.hypercopy.data.systemlink.systemLinkStateLabelRes
import io.github.hypercopy.HyperLog
import io.github.hypercopy.R
import io.github.hypercopy.ui.components.LoadingPage
import io.github.hypercopy.ui.components.EmptyPage
import io.github.hypercopy.ui.components.PackageIcon
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingXs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Switch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 系统链接里某个 App 的授权详情。
 *
 * 这个页面原来自己拼 Scaffold + TopAppBar，而且整段函数体多缩进了一层；现在统一走
 * [SecondaryPageScaffold]，标题栏形态和规则编辑、规则浏览一致，加载态也从「复用页面标题
 * 当占位文字」换成进度圈，不会再出现看起来像标题错位的文案。
 */
@Composable
fun SystemLinkAppDetailPage(
    packageName: String,
    userId: Int,
    appLabel: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val systemLinkRepository = remember { SystemLinkRepository(context.applicationContext) }
    var systemLinkApp by remember { mutableStateOf<SystemLinkApp?>(null) }
    var isLoading by remember { mutableStateOf(true) }

    suspend fun loadApp() {
        val apps = withContext(Dispatchers.IO) {
            runCatching { systemLinkRepository.readApps(userId) }
                .getOrElse { throwable ->
                    HyperLog.d(HyperLog.TAG, "load system links failed", throwable)
                    emptyList()
                }
        }
        systemLinkApp = apps.firstOrNull { it.packageName == packageName }
        isLoading = false
    }

    LaunchedEffect(packageName, userId) {
        isLoading = true
        loadApp()
    }

    SecondaryPageScaffold(
        title = appLabel.ifBlank { packageName },
        onBack = onBack,
    ) { paddingValues, scrollModifier ->
        if (isLoading) {
            LoadingPage(modifier = Modifier.padding(paddingValues))
            return@SecondaryPageScaffold
        }

        val app = systemLinkApp
        if (app == null) {
            // 空态统一走 EmptyPage：以前这里自己拼一段灰色小字，留白用的是卡片内边距，
            // 跟记录页、候选页的「标题 + 说明」两行空态不是一套东西。
            EmptyPage(
                title = stringResource(R.string.system_link_app_unavailable_title),
                summary = stringResource(R.string.rule_system_empty_description),
                modifier = Modifier.padding(paddingValues),
            )
            return@SecondaryPageScaffold
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .then(scrollModifier)
                .padding(paddingValues),
            contentPadding = PaddingValues(SpacingMd),
            verticalArrangement = Arrangement.spacedBy(SpacingMd),
        ) {
            item {
                AppInfoCard(app = app)
            }
            item {
                AppLinkAllowedCard(
                    app = app,
                    onEnabledChange = { enabled ->
                        scope.launch {
                            withContext(Dispatchers.IO) {
                                runCatching {
                                    systemLinkRepository.setLinkHandlingAllowed(userId, app.packageName, enabled)
                                }.onFailure { HyperLog.d(HyperLog.TAG, "toggle app system link failed", it) }
                            }
                            loadApp()
                        }
                    },
                )
            }
            if (app.domains.isNotEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.rule_system_app_link_allowed_summary),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        modifier = Modifier.padding(start = SpacingXs),
                    )
                }
                items(app.domains, key = { it.host }) { domain ->
                    DomainCard(
                        domain = domain,
                        onEnabledChange = { enabled ->
                            scope.launch {
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        systemLinkRepository.setDomainEnabled(userId, app.packageName, domain.host, enabled)
                                    }.onFailure { HyperLog.d(HyperLog.TAG, "toggle domain link failed", it) }
                                }
                                loadApp()
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun AppInfoCard(app: SystemLinkApp) {
    Card {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(CardInnerPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PackageIcon(packageName = app.packageName, modifier = Modifier.padding(end = SpacingMd))
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(SpacingXs),
            ) {
                Text(text = app.label, style = MiuixTheme.textStyles.headline1)
                Text(
                    text = app.packageName,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun AppLinkAllowedCard(
    app: SystemLinkApp,
    onEnabledChange: (Boolean) -> Unit,
) {
    Card {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(CardInnerPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SpacingXs)) {
                Text(text = stringResource(R.string.rule_system_app_link_allowed), style = MiuixTheme.textStyles.headline1)
                Text(
                    text = stringResource(R.string.rule_system_app_link_allowed_summary),
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Switch(
                checked = app.linkHandlingAllowed,
                // 用开关给的新值，不用「取反当前状态」：连点两下时后者两次都拿同一份已经
                // 过期的状态算，第二下等于把第一下又写回去一遍，看着像点了没反应
                onCheckedChange = { onEnabledChange(it) },
            )
        }
    }
}

@Composable
private fun DomainCard(
    domain: SystemLinkDomain,
    onEnabledChange: (Boolean) -> Unit,
) {
    val isVerified = domain.state.equals("verified", ignoreCase = true)
    Card {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(CardInnerPadding),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(SpacingXs)) {
                Text(text = domain.host, style = MiuixTheme.textStyles.headline1)
                Text(
                    // 系统状态是原样的小写英文，认得出来的翻成中文，认不出来才显示原文
                    text = systemLinkStateLabelRes(domain.state)
                        ?.let { stringResource(it) } ?: domain.state,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Switch(
                checked = if (isVerified) true else domain.enabled,
                enabled = !isVerified,
                onCheckedChange = { enabled ->
                    if (!isVerified) onEnabledChange(enabled)
                },
            )
        }
    }
}