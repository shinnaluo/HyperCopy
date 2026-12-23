package io.github.hypercopy.ui.pages.rules

import android.content.pm.PackageManager
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.Config
import io.github.hypercopy.data.rules.CloudRule
import io.github.hypercopy.data.rules.CloudIgnoreStore
import io.github.hypercopy.data.rules.CLOUD_RULE_ID_PREFIX
import io.github.hypercopy.data.rules.CloudRulesRepository
import io.github.hypercopy.data.rules.CloudVersionStore
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.SmsPackStore
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.R
import io.github.hypercopy.ui.components.CategoryChip
import io.github.hypercopy.ui.components.LoadingPageWithDefaultLabel
import io.github.hypercopy.ui.components.EmptyTextBlock
import io.github.hypercopy.ui.components.folderName
import io.github.hypercopy.ui.components.PackageIcon
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.components.SettingsRow
import io.github.hypercopy.ui.components.SettingsRowProgress
import io.github.hypercopy.ui.components.SmallIconButton
import io.github.hypercopy.ui.components.titleRes
import io.github.hypercopy.ui.framework.AppIconSize
import io.github.hypercopy.ui.framework.CapsuleShape
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.IconSizeSm
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.PagePadding
import io.github.hypercopy.ui.framework.SpacingMd
import io.github.hypercopy.ui.framework.SpacingSm
import io.github.hypercopy.ui.framework.SpacingXs
import io.github.hypercopy.ui.framework.StatusColors
import io.github.hypercopy.ui.framework.pageContentPadding
import io.github.hypercopy.ui.framework.pageHeaderPadding
import io.github.hypercopy.ui.framework.toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.icon.basic.Check
import top.yukonga.miuix.kmp.icon.extended.Download
import top.yukonga.miuix.kmp.icon.extended.Refresh
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.ui.unit.Dp

@Composable
fun CloudRulesPage(
    modifier: Modifier = Modifier,
    topContentPadding: Dp = PagePadding,
    bottomContentPadding: Dp = PageBottomInset,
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
    val versionStore = remember { CloudVersionStore(context.applicationContext) }
    val packStore = remember { SmsPackStore(context.applicationContext) }
    val ignoreStore = remember { CloudIgnoreStore(context.applicationContext) }

    var selectedCategory by remember { mutableStateOf(RulePageCategory.Link) }
    var searchQuery by remember { mutableStateOf("") }
    var cloudRules by remember { mutableStateOf<List<CloudRule>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    // 本地四本账（已下载 id、包名+名字主干、远端 hash、短信关键词包）合成一个快照
    var installState by remember { mutableStateOf(CloudInstallState()) }
    // 用户自己删过的云端规则：批量下载按这本名册跳过，页面上也能一键恢复
    var ignored by remember { mutableStateOf<Map<String, String>>(emptyMap()) }
    var installedPackageNames by remember { mutableStateOf<Set<String>>(emptySet()) }
    val rulesCache = remember { mutableStateMapOf<RulePageCategory, List<CloudRule>>() }
    val downloadingIds = remember { mutableStateMapOf<String, Boolean>() }

    // 读的是规则文件（首解析要解一遍 JSON）加两本账，全部走 IO：
    // 之前这段直接在 ON_RESUME 观察者里同步跑，规则一多回前台会顿一下
    suspend fun refreshDownloadedIds() {
        val snapshot = withContext(Dispatchers.IO) {
            val localRules = localRepository.readRules()
            CloudInstallState(
                downloadedIds = localRules.map { it.id }.toSet(),
                // 本地规则的「包名 + 名字主干」：从规则包导入的规则 id 不是 cloud_ 开头，
                // 只比 id 会把它判成没装，下载一次就又存一份一模一样的
                installedKeys = localRules.map { it.ruleNameKey() }.toSet(),
                // stableId -> 下载时的远端 hash；和列表里的 hash 不一致就是「远端改过了」
                installedHashes = versionStore.read(),
                smsPacks = packStore.read(),
                // 云端列表要知道「本地这条被停用了」，否则下载过但停用的规则看着像在生效。
                // id 与名字主干各记一份：导入来的规则 id 对不上，只记 id 会漏判
                enabledIds = localRules.filter { it.enabled }.map { it.id }.toSet(),
                enabledKeys = localRules.filter { it.enabled }.map { it.ruleNameKey() }.toSet(),
            )
        }
        installState = snapshot
        ignored = withContext(Dispatchers.IO) { ignoreStore.read() }
    }

    // 请求代号：快速连点分类时，先发出去的那次可能后回来，不能让它把当前分类的列表盖掉
    // （界面上高亮「验证码」、列表里却还是「链接」，再点安装就装错分类）
    var requestSeq by remember { mutableStateOf(0) }

    fun loadRules(category: RulePageCategory, forceRefresh: Boolean = false, showSuccessToast: Boolean = false) {
        requestSeq += 1
        val seq = requestSeq
        if (!forceRefresh) {
            rulesCache[category]?.let {
                cloudRules = it
                error = null
                // 上一次请求还在飞也没关系：它的结果会被代号挡掉，这里不能留着它的 loading
                loading = false
                scope.launch { refreshDownloadedIds() }
                return
            }
        }
        scope.launch {
            loading = true
            error = null
            if (!forceRefresh) cloudRules = emptyList()
            // 本地簿记（规则库 + 三本账）和网络列表并行取，但要等它回来再让列表露面：
            // 以前是先把列表画出来、再补簿记，首帧整屏都写着「下载」，几十毫秒后齐刷刷跳成
            // 「已安装」，看着像卡了一下，还容易让人以为规则没装上又点一遍
            val installJob = launch { refreshDownloadedIds() }
            val result = runCatching { cloudRepository.listRules(category.folderName()) }
            // 列表本身有效，缓存照写；但界面状态只有最新的那次请求能改
            result.onSuccess { rulesCache[category] = it }
            installJob.join()
            if (seq != requestSeq) return@launch
            result
                .onSuccess {
                    cloudRules = it
                    if (showSuccessToast) {
                        context.toast(R.string.cloud_toast_refresh_success)
                    }
                }
                .onFailure {
                    val message = context.getString(cloudRuleErrorTextRes(it))
                    error = message
                    // 错误卡只在列表为空时画，所以「已经有内容、这次刷新失败」在界面上是无声的：
                    // 列表还挂着上一份数据，用户以为刷新成功了
                    if (cloudRules.isNotEmpty()) context.toast(message)
                }
            loading = false
        }
    }

    // 下载簿记（单条、批量、撤包）全在 CloudRulesDownloadFlow 里，页面只负责触发和刷新
    val downloadFlow = remember(cloudRepository) {
        CloudRulesDownloadFlow(
            context = context,
            cloudRepository = cloudRepository,
            localRepository = localRepository,
            versionStore = versionStore,
            packStore = packStore,
            settingsRepository = settingsRepository,
            ignoreStore = ignoreStore,
        )
    }

    fun downloadBatch(candidates: List<CloudRule>) {
        scope.launch {
            downloadFlow.downloadBatch(
                candidates = candidates,
                downloadingIds = downloadingIds,
                installState = installState,
                category = selectedCategory,
                ignoredIds = ignored.keys,
                refresh = ::refreshDownloadedIds,
            )
        }
    }

    /** 「恢复已忽略」：清空名册，下次「下载全部」就会重新把这些装回来。 */
    fun restoreIgnored() {
        scope.launch {
            val count = withContext(Dispatchers.IO) { ignoreStore.clear() }
            refreshDownloadedIds()
            if (count > 0) context.toast(context.getString(R.string.cloud_ignored_restored, count))
        }
    }

    fun downloadInstalledRules() {
        val installedRules = cloudRules.filter { it.packageName in installedPackageNames }
        downloadBatch(installedRules)
    }

    LaunchedEffect(selectedCategory) { loadRules(selectedCategory) }
    // 规则页装完/导入完再回到这里，本地规则已经变了：不重读就会一直显示「安装」
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) scope.launch { refreshDownloadedIds() }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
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
                val matchesInstalled = !showInstalledOnly ||
                    rule.packageName.isBlank() ||
                    rule.packageName in installedPackageNames
                val matchesQuery = query.isEmpty() ||
                    rule.name.contains(query, ignoreCase = true) ||
                    rule.packageName.contains(query, ignoreCase = true)
                matchesInstalled && matchesQuery
            }
        }
    }

    fun handleDownload(rule: CloudRule) {
        val wasOutdated = rule.isOutdatedIn(installState)
        scope.launch {
            downloadFlow.downloadOne(
                rule = rule,
                downloadingIds = downloadingIds,
                wasOutdated = wasOutdated,
                refresh = ::refreshDownloadedIds,
            )
        }
    }

    /** 撤包：只回退这个包记下的词，用户自己手填的关键词不动。 */
    fun handleRemovePack(rule: CloudRule) {
        val pack = installState.smsPacks[rule.stableId()] ?: return
        scope.launch {
            val removed = withContext(Dispatchers.IO) { downloadFlow.removeSmsPack(rule, pack.keywords) }
            refreshDownloadedIds()
            context.toast(context.getString(R.string.cloud_toast_sms_removed, rule.name, removed))
        }
    }

    // 错误文案要非空才能画错误卡：先摘成局部 val，分支里就不用再断言
    val failure = error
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
                failure != null && cloudRules.isEmpty() -> CloudRulesError(
                    message = failure,
                    onRetry = { loadRules(selectedCategory) },
                    bottomContentPadding = bottomContentPadding,
                )

                else -> CloudRulesListBody(
                    selectedCategory = selectedCategory,
                    filteredRules = filteredRules,
                    installState = installState,
                    downloadingIds = downloadingIds,
                    ignoredIds = ignored.keys,
                    // 名册是按分类记的：切到「验证码」时只说这一分类下被忽略了几条
                    ignoredCount = ignored.keys.count {
                        it.startsWith("${CLOUD_RULE_ID_PREFIX}${selectedCategory.folderName()}_")
                    },
                    searchQuery = searchQuery,
                    onSearchChange = { searchQuery = it },
                    onDownloadAll = { downloadBatch(filteredRules) },
                    onDownload = { handleDownload(it) },
                    onRemovePack = { handleRemovePack(it) },
                    onRestoreIgnored = { restoreIgnored() },
                    bottomContentPadding = bottomContentPadding,
                )
            }
        }
    }
}

@Composable
private fun CloudRulesHeader(
    topContentPadding: Dp,
    selectedCategory: RulePageCategory,
    onSelected: (RulePageCategory) -> Unit,
) {
    // 云规则是规则页的一个分区，类型切换必须和上一层的选择器同一种写法。
    // 这里原来和上面那排分类胶囊一样，是三个等分大按钮：进云规则后同一页上下两套导航语言，
    // 首屏又被三个按钮吃掉一行。三个分类里总有一个是当前项，剩下两个直接摆出来点一下就切，
    // 比让用户每次展开卡片再选少一步：左边是当前类型的选择器，右边是另外两个。
    var expanded by remember { mutableStateOf(false) }
    val categories = listOf(RulePageCategory.Link, RulePageCategory.Text, RulePageCategory.Sms)
    val others = categories.filter { it != selectedCategory }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .pageHeaderPadding(topContentPadding),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(SpacingSm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FilterSelectChip(
                label = stringResource(R.string.cloud_type_filter_label),
                value = stringResource(selectedCategory.titleRes()),
                expanded = expanded,
                onClick = { expanded = !expanded },
                modifier = Modifier.weight(1f),
            )
            others.forEach { category ->
                CategoryChip(
                    text = stringResource(category.titleRes()),
                    selected = false,
                    onClick = {
                        expanded = false
                        onSelected(category)
                    },
                )
            }
        }
        if (expanded) {
            RuleFilterPanelCard(
                options = categories.map { category ->
                    RuleFilterOption(
                        key = category.name,
                        label = stringResource(category.titleRes()),
                        selected = category == selectedCategory,
                    )
                },
                onSelect = { option ->
                    expanded = false
                    categories.firstOrNull { it.name == option.key }?.let(onSelected)
                },
                modifier = Modifier.padding(top = SpacingXs),
            )
        }
    }
}

@Composable
private fun CloudRulesLoading() {
    // 等网络这一处要给一句「加载中」：空圈摆几秒，用户不知道是在等还是卡死了
    LoadingPageWithDefaultLabel()
}

@Composable
private fun CloudRulesError(
    message: String,
    onRetry: () -> Unit,
    bottomContentPadding: Dp,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        // 顶栏已经把 topContentPadding 吃掉了（它自己开始于那个位置），这一栏只用常规间距，
        // 和正常列表那支一致：以前这里再叠一次，错误卡比列表低 topContentPadding 那么多
        contentPadding = pageContentPadding(top = SpacingXs, bottom = bottomContentPadding),
        verticalArrangement = Arrangement.spacedBy(SpacingMd),
    ) {
        item {
            Card {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(CardInnerPadding),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(SpacingMd),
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
internal fun CloudRulesEmptyCard(isSearching: Boolean, isSms: Boolean) {
    Card {
        Column(
            modifier = Modifier.fillMaxWidth().padding(CardInnerPadding),
            verticalArrangement = Arrangement.spacedBy(SpacingSm),
        ) {
            EmptyTextBlock(
                title = stringResource(
                    when {
                        isSearching -> R.string.cloud_no_match
                        isSms -> R.string.cloud_sms_empty
                        else -> R.string.cloud_empty
                    },
                ),
                summary = stringResource(
                    when {
                        isSearching -> R.string.cloud_no_match_hint
                        isSms -> R.string.cloud_sms_empty_description
                        else -> R.string.cloud_empty_hint
                    },
                ),
            )
        }
    }
}

/**
 * 「删过、云上还有」的提示条：只在本分类确实有被忽略的条目时出现。
 *
 * 不放进设置页也不做成弹窗：它解释的是「下载全部为什么少装了几条」，
 * 必须挨着那个按钮说，否则用户只会觉得下载漏了。
 */
@Composable
internal fun CloudIgnoredHintCard(count: Int, onRestore: () -> Unit) {
    Card {
        SettingsRow(
            title = stringResource(R.string.cloud_ignored_title, count),
            summary = stringResource(R.string.cloud_ignored_summary),
            leading = {
                Box(
                    modifier = Modifier
                        .padding(end = SpacingMd)
                        .size(AppIconSize)
                        .clip(CapsuleShape)
                        .background(MiuixTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(IconSizeSm),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            },
            onClick = null,
            trailing = {
                TextButton(
                    text = stringResource(R.string.cloud_ignored_restore),
                    onClick = onRestore,
                    colors = ButtonDefaults.textButtonColorsPrimary(),
                )
            },
        )
    }
}

/** 短信分类的条目是关键词包，副标题说的是「会往设置里加什么」，不是包名。 */
@Composable
internal fun CloudSmsPackCard(
    rule: CloudRule,
    added: Boolean,
    addedKeywordCount: Int,
    downloading: Boolean,
    onDownload: () -> Unit,
    onRemove: () -> Unit,
) {
    // 已加入的包点一下是撤销，所以副标题要把「加了多少词」说清楚，别让人误以为又加一遍
    val summary = if (added) {
        stringResource(R.string.cloud_sms_pack_added_summary, addedKeywordCount)
    } else {
        stringResource(R.string.cloud_sms_pack_summary)
    }
    Card {
        SettingsRow(
            title = rule.name,
            summary = summary,
            leading = {
                Box(
                    modifier = Modifier
                        .padding(end = SpacingMd)
                        .size(AppIconSize)
                        .clip(CapsuleShape)
                        .background(MiuixTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = MiuixIcons.Basic.Check,
                        contentDescription = null,
                        modifier = Modifier.size(IconSizeSm),
                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            },
            onClick = if (downloading) null else if (added) onRemove else onDownload,
            trailing = {
                if (downloading) {
                    SettingsRowProgress()
                } else {
                    SmallIconButton(
                        icon = if (added) MiuixIcons.Basic.Check else MiuixIcons.Download,
                        contentDescription = stringResource(if (added) R.string.cloud_sms_remove else R.string.cloud_sms_add),
                        onClick = if (added) onRemove else onDownload,
                        tint = if (added) StatusColors.Success else MiuixTheme.colorScheme.onSurface,
                        backgroundColor = if (added) {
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

@Composable
internal fun CloudRuleCard(
    rule: CloudRule,
    downloaded: Boolean,
    outdated: Boolean,
    disabledLocally: Boolean = false,
    ignored: Boolean = false,
    downloading: Boolean,
    onDownload: () -> Unit,
) {
    // 布局直接复用设置页那行：左边图标槽、标题 + 副标题、右侧放操作。
    // 以前这里是自绘 Row 且横距写 16dp，和本地规则卡的 14dp 对不齐。
    val summaryText = rule.packageName.ifBlank { stringResource(R.string.cloud_generic_rule) }
    Card {
        SettingsRow(
            title = rule.name,
            // 「有新版本」比「已停用」更要紧：先提醒更新，更新完还是停用状态再说那一句；
            // 「删过」放最后：它只是解释「为什么下载全部跳过了这条」，不影响点它安装
            summary = when {
                outdated -> stringResource(R.string.cloud_rule_outdated_summary, summaryText)
                disabledLocally -> stringResource(R.string.cloud_rule_disabled_summary, summaryText)
                ignored -> stringResource(R.string.cloud_rule_ignored_summary, summaryText)
                else -> summaryText
            },
            leading = { PackageIcon(packageName = rule.packageName, modifier = Modifier.padding(end = SpacingMd)) },
            onClick = if (downloading) null else onDownload,
            trailing = {
                if (downloading) {
                    SettingsRowProgress()
                } else {
                    // 有新版本时把对勾换回下载图标：这一下点下去是「更新」，不是「已装」
                    val isUpToDate = downloaded && !outdated
                    SmallIconButton(
                        icon = if (isUpToDate) MiuixIcons.Basic.Check else MiuixIcons.Download,
                        contentDescription = stringResource(if (isUpToDate) R.string.action_update_rule else R.string.action_download_rule),
                        onClick = onDownload,
                        tint = if (isUpToDate) StatusColors.Success else MiuixTheme.colorScheme.onSurface,
                        backgroundColor = if (isUpToDate) {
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
