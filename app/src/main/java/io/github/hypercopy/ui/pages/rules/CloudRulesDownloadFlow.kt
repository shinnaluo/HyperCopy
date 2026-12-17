package io.github.hypercopy.ui.pages.rules

import android.content.Context
import io.github.hypercopy.R
import io.github.hypercopy.data.rules.CloudRule
import io.github.hypercopy.data.rules.CloudRuleException
import io.github.hypercopy.data.rules.CloudRulesRepository
import io.github.hypercopy.data.rules.CloudVersionStore
import io.github.hypercopy.data.rules.RuleRepository
import io.github.hypercopy.data.rules.SmsPackStore
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.components.folderName
import io.github.hypercopy.ui.framework.toast
import io.github.hypercopy.ui.framework.toastLong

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
    val keywords: Int = 0,
)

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
}

internal fun cloudBatchMessage(tally: CloudBatchTally, sms: Boolean): CloudBatchMessage {
    if (sms) return if (tally.failed > 0) CloudBatchMessage.SmsPartial else CloudBatchMessage.SmsDone
    if (tally.failed > 0) {
        // 全失败要给一句独立的说法：报「已添加 0 条」看不出是失败还是没活干
        return if (tally.changed + tally.unchanged == 0) CloudBatchMessage.AllFailed else CloudBatchMessage.Partial
    }
    return if (tally.unchanged > 0 && tally.changed == 0) CloudBatchMessage.AllLatest else CloudBatchMessage.AllChanged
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
                downloadSmsPack(rule)
                return
            }
            runCatching { cloudRepository.downloadRule(rule) }
                .onSuccess { config ->
                    val written = localRepository.mergeRule(config)
                    versionStore.save(rule.stableId(), rule.hash)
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
        refresh: suspend () -> Unit,
    ) {
        // 远端改过的那几条也要一起补，不然「下载全部」永远只会补缺不补新
        val rules = candidates.filter { rule ->
            rule.isPendingIn(installState) && downloadingIds[rule.fileName] != true
        }
        if (rules.isEmpty()) {
            context.toast(R.string.cloud_toast_no_installed_rules_to_download)
            return
        }
        var changed = 0
        var unchanged = 0
        var failed = 0
        var packs = 0
        var keywordCount = 0
        rules.forEach { rule ->
            downloadingIds[rule.fileName] = true
            if (rule.isSmsPack()) {
                runCatching { cloudRepository.downloadSmsKeywords(rule) }
                    .onSuccess { keywords ->
                        keywordCount += settingsRepository.mergeSmsKeywords(keywords)
                        packStore.save(rule.stableId(), rule.name, keywords)
                        packs++
                    }
                    .onFailure { failed++ }
            } else {
                runCatching { cloudRepository.downloadRule(rule) }
                    .onSuccess { config ->
                        // mergeRule 返回 false 是「本地已经一模一样」，不是失败：
                        // 以前这种不计进成功数，整批都是最新时会报「已添加 0 条」，看着像没装上
                        if (localRepository.mergeRule(config)) changed++ else unchanged++
                        versionStore.save(rule.stableId(), rule.hash)
                    }
                    .onFailure { failed++ }
            }
            downloadingIds[rule.fileName] = false
        }
        refresh()
        val tally = CloudBatchTally(
            changed = changed,
            unchanged = unchanged,
            failed = failed,
            packs = packs,
            keywords = keywordCount,
        )
        context.toastLong(
            when (cloudBatchMessage(tally, sms = category == RulePageCategory.Sms)) {
                CloudBatchMessage.AllFailed -> context.getString(R.string.cloud_toast_batch_all_failed, failed)
                CloudBatchMessage.AllChanged -> context.getString(R.string.cloud_toast_batch_added, changed)
                CloudBatchMessage.AllLatest -> context.getString(R.string.cloud_toast_batch_latest, unchanged)
                CloudBatchMessage.Partial -> context.getString(R.string.cloud_toast_batch_partial, changed, failed)
                CloudBatchMessage.SmsDone -> context.getString(R.string.cloud_toast_sms_batch_added, tally.packs, keywordCount)
                CloudBatchMessage.SmsPartial -> context.getString(R.string.cloud_toast_sms_batch_partial, tally.packs, keywordCount, failed)
            },
        )
    }

    /** 撤包：只回退这个包记下的词，用户自己手填的关键词不动。返回撤掉的词数。 */
    suspend fun removeSmsPack(rule: CloudRule, keywords: List<String>): Int {
        val removed = settingsRepository.removeSmsKeywords(keywords)
        packStore.remove(rule.stableId())
        return removed
    }

    private suspend fun downloadSmsPack(rule: CloudRule) {
        runCatching { cloudRepository.downloadSmsKeywords(rule) }
            .onSuccess { keywords ->
                val added = settingsRepository.mergeSmsKeywords(keywords)
                // 记下这个包塞进了哪些词，撤的时候按这本账回退
                packStore.save(rule.stableId(), rule.name, keywords)
                context.toast(
                    if (added > 0) {
                        context.getString(R.string.cloud_toast_sms_added, rule.name, added)
                    } else {
                        context.getString(R.string.cloud_toast_sms_already_present, rule.name)
                    },
                )
            }
            .onFailure { context.toast(downloadFailedText(it)) }
    }

    private fun downloadFailedText(error: Throwable): String = context.getString(
        R.string.cloud_toast_download_failed,
        (error as? CloudRuleException)?.message ?: error.message,
    )
}
