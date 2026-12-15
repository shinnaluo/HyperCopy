package io.github.hypercopy.ui.pages.rules

import io.github.hypercopy.data.rules.CloudRule
import io.github.hypercopy.data.rules.SmsPack
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `CloudRule.view()` 与四个单点判断必须始终一致。
 *
 * 列表一屏几十张卡片现在只读一次 `view()`，如果它跟 `isInstalledIn` / `isOutdatedIn` /
 * `isDisabledLocallyIn` / `isPendingIn` 哪天跑偏，界面上就会出现「装了却提示装」「停用了还显示正常」
 * 这类只在特定账本组合下才复现的错。这组用例把矩阵铺开对拍。
 */
class CloudRuleViewTest {

    private fun rule(
        name: String = "115分享链接",
        packageName: String = "com.115.pan",
        fileName: String = "115-分享链接.json",
        folder: String = "link",
        hash: String = "h1",
    ) = CloudRule(
        name = name,
        packageName = packageName,
        fileName = fileName,
        folder = folder,
        downloadUrl = "https://example.com/$fileName",
        size = 1L,
        hash = hash,
    )

    private val cloudRule = rule()
    private val id = cloudRule.stableId()
    private val key = cloudRule.ruleNameKey()

    private fun assertMatchesPredicates(rule: CloudRule, state: CloudInstallState) {
        val view = rule.view(state)
        // 短信包的「装上没」只看关键词账本，规则账本对它不适用
        assertEquals(if (rule.isSmsPack()) state.hasSmsPack(rule) else rule.isInstalledIn(state), view.installed)
        assertEquals(rule.isOutdatedIn(state), view.outdated)
        assertEquals(rule.isDisabledLocallyIn(state), view.disabledLocally)
        assertEquals(rule.isPendingIn(state), view.pending)
    }

    @Test
    fun viewMatchesPredicatesForEveryBookCombination() {
        // 八本账的关键组合：没装 / 按 id 装 / 按名字装 / 停用 / 过期 / 短信包 / 老版本无 hash
        val states = listOf(
            CloudInstallState(),
            CloudInstallState(downloadedIds = setOf(id), enabledIds = setOf(id), installedHashes = mapOf(id to "h1")),
            CloudInstallState(downloadedIds = setOf(id), installedHashes = mapOf(id to "h1")),
            CloudInstallState(downloadedIds = setOf(id), enabledIds = setOf(id), installedHashes = mapOf(id to "h0")),
            CloudInstallState(installedKeys = setOf(key), enabledKeys = setOf(key)),
            CloudInstallState(installedKeys = setOf(key)),
            CloudInstallState(downloadedIds = setOf("cloud_other_other")),
            CloudInstallState(smsPacks = mapOf(id to SmsPack(id, "短信包", listOf("a", "b")))),
        )
        states.forEach { state ->
            assertMatchesPredicates(cloudRule, state)
            assertMatchesPredicates(rule(hash = ""), state)
            assertMatchesPredicates(rule(folder = "sms", fileName = "短信包.json", hash = ""), state)
        }
    }

    @Test
    fun importedRuleDisabledIsReportedByKeyBook() {
        val state = CloudInstallState(installedKeys = setOf(key))

        val view = cloudRule.view(state)

        assertTrue(view.installed)
        // 规则包导入的规则 id 不是 cloud_ 开头，只比 id 会漏掉这一支
        assertTrue(view.disabledLocally)
        assertTrue(view.pending.not())
    }

    @Test
    fun idBookTakesPriorityOverKeyBookWhenBothPresent() {
        // 云端下载的那条是启用的，规则包里还留着一份同名的停用副本：以 id 账本为准
        val state = CloudInstallState(
            downloadedIds = setOf(id),
            enabledIds = setOf(id),
            installedKeys = setOf(key),
            installedHashes = mapOf(id to "h1"),
        )

        assertFalse(cloudRule.isDisabledLocallyIn(state))
        assertFalse(cloudRule.view(state).disabledLocally)
    }

    @Test
    fun outdatedDownloadedRuleStaysPending() {
        val state = CloudInstallState(
            downloadedIds = setOf(id),
            enabledIds = setOf(id),
            installedHashes = mapOf(id to "old"),
        )

        val view = cloudRule.view(state)
        assertTrue(view.installed)
        assertTrue(view.outdated)
        assertTrue(view.pending)
        assertFalse(view.disabledLocally)
    }

    @Test
    fun blankRemoteHashNeverCountsAsOutdated() {
        val state = CloudInstallState(
            downloadedIds = setOf(id),
            enabledIds = setOf(id),
            installedHashes = mapOf(id to "whatever"),
        )

        assertFalse(rule(hash = "").view(state).outdated)
    }

    @Test
    fun missingLocalHashIsNotMistakenForOutdated() {
        // 老版本下载的规则没记过 hash：当成「没过期」，否则列表常年挂「有更新」
        val state = CloudInstallState(downloadedIds = setOf(id), enabledIds = setOf(id))

        assertFalse(cloudRule.isOutdatedIn(state))
        assertFalse(cloudRule.view(state).outdated)
    }

    @Test
    fun smsPackReportsKeywordCountAndNeverDisabled() {
        val pack = rule(name = "短信验证码", folder = "sms", fileName = "短信包.json", hash = "")
        val packId = pack.stableId()

        val missing = pack.view(CloudInstallState())
        assertEquals(0, missing.smsKeywordCount)
        assertFalse(missing.smsPackAdded)
        assertTrue(missing.pending)

        val installed = pack.view(CloudInstallState(smsPacks = mapOf(packId to SmsPack(packId, "短信包", listOf("a", "b", "c")))))
        assertEquals(3, installed.smsKeywordCount)
        assertTrue(installed.smsPackAdded)
        assertFalse(installed.pending)
        assertFalse(installed.disabledLocally)
    }

    @Test
    fun smsPackNeverMarkedDisabledOnDownloadedRule() {
        // 短信包即使 id 落在 downloadedIds 里，也不该被当成「已安装的规则」去标停用
        val pack = rule(name = "短信验证码", folder = "sms", fileName = "短信包.json", hash = "")
        val state = CloudInstallState(downloadedIds = setOf(pack.stableId()))

        assertFalse(pack.isDisabledLocallyIn(state))
        assertFalse(pack.view(state).disabledLocally)
    }

    @Test
    fun ruleNameKeyDropsBracketSuffixAndCase() {
        assertEquals(
            rule(name = "115分享链接（云取）").ruleNameKey(),
            rule(name = "115分享链接").ruleNameKey(),
        )
        assertEquals(
            rule(name = "115分享链接(云下载)").ruleNameKey(),
            rule(name = "115分享链接").ruleNameKey(),
        )
        // 大小写和空格不参与比对，但包名参与
        assertTrue(rule(name = "115 SHARE").ruleNameKey() != rule(name = "115 share", packageName = "com.other").ruleNameKey())
    }
}