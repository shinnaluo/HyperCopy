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
        var successCount = 0
        var keywordCount = 0
        rules.forEach { rule ->
            downloadingIds[rule.fileName] = true
            if (rule.isSmsPack()) {
                runCatching { cloudRepository.downloadSmsKeywords(rule) }
                    .onSuccess { keywords ->
                        keywordCount += settingsRepository.mergeSmsKeywords(keywords)
                        successCount++
                        packStore.save(rule.stableId(), rule.name, keywords)
                    }
            } else {
                runCatching { cloudRepository.downloadRule(rule) }
                    .onSuccess { config ->
                        // 和规则包导入共用一套判定：同一条规则换个来源下载不会再变成两份
                        if (localRepository.mergeRule(config)) successCount++
                        versionStore.save(rule.stableId(), rule.hash)
                    }
            }
            downloadingIds[rule.fileName] = false
        }
        refresh()
        context.toast(
            if (category == RulePageCategory.Sms) {
                context.getString(R.string.cloud_toast_sms_batch_added, successCount, keywordCount)
            } else {
                context.getString(R.string.cloud_toast_batch_added, successCount)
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
