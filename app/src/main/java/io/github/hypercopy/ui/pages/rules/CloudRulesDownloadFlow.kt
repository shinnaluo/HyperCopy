package io.github.hypercopy.ui.pages.rules

import android.content.Context
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.CloudRule
import io.github.hypercopy.data.rules.CloudIgnoreStore
import io.github.hypercopy.data.rules.CloudRulesRepository
import io.github.hypercopy.data.rules.CloudVersionStore
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.SmsPackStore
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.components.folderName
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.framework.toastLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 批量安装的账。
 *
 * [changed] 是真写进去（新增或覆盖）的条数，[unchanged] 是本地本来就和远端一样的条数，
 * [failed] 是下载或落盘出错的条数。以前只有「成功条数」一个数：全是「已是最新」时会报
 * 「已添加 0 条」，看着像整批失败；有两条没下下来也照样报「已添加 N 条」，静默吞掉。
 */
internal data class CloudBatchTally(
    val changed: Int = 0,
    val unchanged: Int = 0,
    val failed: Int = 0,
    /** 短信批里真正装上（写入或原本已存在）的包数。 */
    val packs: Int = 0,
    /** 这批短信包真正新塞进去的词数（`mergeSmsKeywords` 返回值之和）。 */
    val keywords: Int = 0,
    /** 用户自己删过、这次故意没装的条数。 */
    val ignored: Int = 0,
)

/** 单条安装的结果。批量里只关心这三档，文案在最后统一拼。 */
internal enum class CloudInstallOutcome { Changed, Unchanged, Failed }

/** 一条的下场，外加短信包这次新塞进去的词数。 */
internal data class CloudInstallResult(
    val outcome: CloudInstallOutcome,
    val keywords: Int = 0,
)

/** 把一条结果记进账。抽出来是为了让计数规则能单测，不靠跑真网络。 */
internal fun CloudBatchTally.record(outcome: CloudInstallOutcome): CloudBatchTally = when (outcome) {
    CloudInstallOutcome.Changed -> copy(changed = changed + 1)
    CloudInstallOutcome.Unchanged -> copy(unchanged = unchanged + 1)
    CloudInstallOutcome.Failed -> copy(failed = failed + 1)
}

/** 一条的下场连同它塞进去的词数一起记账；以前这里只记下场，词数另开一个局部变量数，两处对不上。 */
internal fun CloudBatchTally.record(result: CloudInstallResult): CloudBatchTally =
    record(result.outcome).copy(keywords = keywords + result.keywords)

/** 批量安装结束后该说哪一句。抽成枚举，文案映射留在界面层。 */
internal enum class CloudBatchMessage {
    /** 一条都没走通，也没有「已是最新」的：整批失败。 */
    AllFailed,
    /** 全部写进去了。 */
    AllChanged,
    /** 全部本来就和远端一致。 */
    AllLatest,
    /** 装了又没装：至少有一条没装上。 */
    Partial,
    /** 短信包：全部成功。 */
    SmsDone,
    /** 短信包：有包没装上。 */
    SmsPartial,
    /** 有活要干，但每一条都在「删除名册」里：一条没装，也不是失败。 */
    AllIgnored,
}

internal fun cloudBatchMessage(tally: CloudBatchTally, sms: Boolean): CloudBatchMessage {
    if (sms) return if (tally.failed > 0) CloudBatchMessage.SmsPartial else CloudBatchMessage.SmsDone
    if (tally.failed > 0) {
        // 全失败要给一句独立的说法：报「已添加 0 条」看不出是失败还是没活干
        return if (tally.changed + tally.unchanged == 0) CloudBatchMessage.AllFailed else CloudBatchMessage.Partial
    }
    // 除了被删名册挡掉的，一条都没动：既不是「已是最新」，也不是失败
    if (tally.changed == 0 && tally.unchanged == 0 && tally.ignored > 0) return CloudBatchMessage.AllIgnored
    return if (tally.unchanged > 0 && tally.changed == 0) CloudBatchMessage.AllLatest else CloudBatchMessage.AllChanged
}

/**
 * 把待装清单按「删除名册」切成两半：左边要装，右边被跳过几条。
 *
 * 抽成纯函数是为了能单测：名册是文件，分布规则不该跟着文件系统一起测。
 */
internal fun partitionIgnored(
    candidates: List<CloudRule>,
    ignoredIds: Set<String>,
): Pair<List<CloudRule>, Int> {
    if (ignoredIds.isEmpty()) return candidates to 0
    val installable = ArrayList<CloudRule>(candidates.size)
    var ignored = 0
    candidates.forEach { rule ->
        if (rule.stableId() in ignoredIds) ignored++ else installable += rule
    }
    return installable to ignored
}

/**
 * 云规则的下载簿记：单条下载、批量下载、短信包撤包。
 *
 * 这三段原来是 `CloudRulesPage` 里三个嵌套在组合中的函数，页面因此揽了网络、合并、
 * 版本账、关键词账和提示文案五件事。抽出来之后页面只管状态和 UI，这里只管「点一下之后干什么」。
 *
 * 每个入口都自己收 tail 的 [downloadingIds] 标记与提示，调用方只负责传参，不用再记一套顺序。
 */
internal class CloudRulesDownloadFlow(
    private val context: Context,
    private val cloudRepository: CloudRulesRepository,
    private val localRepository: RuleRepository,
    private val versionStore: CloudVersionStore,
    private val packStore: SmsPackStore,
    private val settingsRepository: SettingsRepository,
    private val ignoreStore: CloudIgnoreStore,
) {
    /** 单条规则：短信包走关键词合并，普通规则走规则库合并，两种都记版本账。 */
    suspend fun downloadOne(
        rule: CloudRule,
        downloadingIds: MutableMap<String, Boolean>,
        wasOutdated: Boolean,
        refresh: suspend () -> Unit,
    ) {
        if (downloadingIds[rule.fileName] == true) return
        downloadingIds[rule.fileName] = true
        try {
            if (rule.folder == RulePageCategory.Sms.folderName()) {
                // 装完得把本地账本重读一遍：这张卡片是根据 smsPacks 画的，不刷新就一直停在
                // 「下载」上，要退出云规则页再进来才翻成「已加入」
                if (downloadSmsPack(rule)) refresh()
                return
            }
            runCatching { cloudRepository.downloadRule(rule) }
                .onSuccess { config ->
                    // 合并要读整库 rules.json 再整份写回，不能在主线程做
                    val written = withContext(Dispatchers.IO) {
                        val merged = localRepository.mergeRule(config)
                        versionStore.save(rule.stableId(), rule.hash)
                        // 用户自己点了这一条：从「删除名册」里划掉，以后批量下载不再跳过它
                        ignoreStore.forget(rule.stableId())
                        merged
                    }
                    refresh()
                    // 内容没变就不说「已添加」，否则用户会以为多出一条
                    context.toast(
                        when {
                            written -> context.getString(R.string.cloud_toast_added, config.name)
                            wasOutdated -> context.getString(R.string.cloud_toast_updated, config.name)
                            else -> context.getString(R.string.cloud_toast_already_present, config.name)
                        },
                    )
                }
                .onFailure { context.toast(downloadFailedText(it)) }
        } finally {
            downloadingIds[rule.fileName] = false
        }
    }

    /** 批量：候选里挑「还没装或有更新」的，逐个下，最后一句汇总提示。 */
    suspend fun downloadBatch(
        candidates: List<CloudRule>,
        downloadingIds: MutableMap<String, Boolean>,
        installState: CloudInstallState,
        category: RulePageCategory,
        ignoredIds: Set<String>,
        refresh: suspend () -> Unit,
    ) {
        // 远端改过的那几条也要一起补，不然「下载全部」永远只会补缺不补新
        val pending = candidates.filter { rule ->
            rule.isPendingIn(installState) && downloadingIds[rule.fileName] != true
        }
        // 用户自己删过的别再装回来：删一次装一次，改不掉也删不干净
        val (rules, ignoredCount) = partitionIgnored(pending, ignoredIds)
        if (rules.isEmpty()) {
            if (ignoredCount > 0) {
                context.toast(context.getString(R.string.cloud_toast_batch_ignored_only, ignoredCount))
            } else {
                context.toast(R.string.cloud_toast_no_installed_rules_to_download)
            }
            return
        }
        var tally = CloudBatchTally(ignored = ignoredCount)
        rules.forEach { rule ->
            downloadingIds[rule.fileName] = true
            // 网络和本地落盘都在 IO：十几条规则逐条读写 rules.json，留在主线程会一路卡帧
            val result = withContext(Dispatchers.IO) { installOne(rule) }
            // 短信包成功一个算一个包：包已存在、关键词没新增也算装上，不然会误报没装上
            tally = tally.record(result)
            if (rule.isSmsPack() && result.outcome != CloudInstallOutcome.Failed) {
                tally = tally.copy(packs = tally.packs + 1)
            }
            downloadingIds[rule.fileName] = false
        }
        refresh()
        val outcome = cloudBatchMessage(tally, sms = category == RulePageCategory.Sms)
        val message = when (outcome) {
            CloudBatchMessage.AllFailed -> context.getString(R.string.cloud_toast_batch_all_failed, tally.failed)
            CloudBatchMessage.AllChanged -> context.getString(R.string.cloud_toast_batch_added, tally.changed)
            CloudBatchMessage.AllLatest -> context.getString(R.string.cloud_toast_batch_latest, tally.unchanged)
            CloudBatchMessage.Partial -> context.getString(R.string.cloud_toast_batch_partial, tally.changed, tally.failed)
            CloudBatchMessage.SmsDone -> context.getString(R.string.cloud_toast_sms_batch_added, tally.packs, tally.keywords)
            CloudBatchMessage.SmsPartial -> context.getString(R.string.cloud_toast_sms_batch_partial, tally.packs, tally.keywords, tally.failed)
            CloudBatchMessage.AllIgnored -> context.getString(R.string.cloud_toast_batch_ignored_only, tally.ignored)
        }
        // 混着装的批次也要交代一句「还有几条没装」，否则用户会以为下载全部装漏了；
        // 全是忽略的那种本身就是这句话，不必再叠一层
        context.toastLong(
            if (tally.ignored > 0 && outcome != CloudBatchMessage.AllIgnored) {
                context.getString(R.string.cloud_toast_batch_ignored_suffix, message, tally.ignored)
            } else {
                message
            },
        )
    }

    /**
     * 装一条，返回下场。批量与单条共用一套合并语义：
     * `mergeRule` 返回 false 是「本地已经一模一样」，不是失败，所以单独算一档。
     */
    private suspend fun installOne(rule: CloudRule): CloudInstallResult {
        if (rule.isSmsPack()) {
            return runCatching { cloudRepository.downloadSmsKeywords(rule) }
                .map { keywords ->
                    val added = settingsRepository.mergeSmsKeywords(keywords)
                    packStore.save(rule.stableId(), rule.name, keywords)
                    CloudInstallResult(CloudInstallOutcome.Changed, added)
                }
                .getOrElse { CloudInstallResult(CloudInstallOutcome.Failed) }
        }
        return runCatching { cloudRepository.downloadRule(rule) }
            .map { config ->
                val merged = localRepository.mergeRule(config)
                // 和单条一致：hash 只在真的问过远端之后才记；合并抛异常时这里根本走不到
                versionStore.save(rule.stableId(), rule.hash)
                CloudInstallResult(
                    if (merged) CloudInstallOutcome.Changed else CloudInstallOutcome.Unchanged,
                )
            }
            .getOrElse { CloudInstallResult(CloudInstallOutcome.Failed) }
    }

    /** 撤包：只回退这个包记下的词，用户自己手填的关键词不动。返回撤掉的词数。 */
    suspend fun removeSmsPack(rule: CloudRule, keywords: List<String>): Int {
        val removed = settingsRepository.removeSmsKeywords(keywords)
        packStore.remove(rule.stableId())
        return removed
    }

    /** 装一个短信包，返回是否装上（`downloadSmsPack` 的上层据此决定要不要重读本地账本）。 */
    private suspend fun downloadSmsPack(rule: CloudRule): Boolean {
        var installed = false
        runCatching { cloudRepository.downloadSmsKeywords(rule) }
            .onSuccess { keywords ->
                // 和普通规则那条路一样，落盘不能在主线程：包账本是读整份 JSON 再原子重写，
                // 关键词还要读一遍本地词表，两个都在点击回调的线程上就是白送一次卡帧
                val added = withContext(Dispatchers.IO) {
                    val count = settingsRepository.mergeSmsKeywords(keywords)
                    // 记下这个包塞进了哪些词，撤的时候按这本账回退
                    packStore.save(rule.stableId(), rule.name, keywords)
                    count
                }
                installed = true
                context.toast(
                    if (added > 0) {
                        context.getString(R.string.cloud_toast_sms_added, rule.name, added)
                    } else {
                        context.getString(R.string.cloud_toast_sms_already_present, rule.name)
                    },
                )
            }
            .onFailure { context.toast(downloadFailedText(it)) }
        return installed
    }

    private fun downloadFailedText(error: Throwable): String = context.getString(
        R.string.cloud_toast_download_failed,
        context.getString(cloudRuleErrorTextRes(error)),
    )
}
