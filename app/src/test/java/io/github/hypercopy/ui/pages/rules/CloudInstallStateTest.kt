package io.github.hypercopy.ui.pages.rules

import io.github.hypercopy.data.rules.CloudRule
import io.github.hypercopy.data.rules.SmsPack
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 云端规则页的「装上没 / 远端改过没 / 还差几条 / 本地停用没」四个判断。
 *
 * 这四处原来写在 composable 的闭包里，跟着界面一起重组，谁也不敢动；抽成纯函数之后
 * 至少能把「同一个 App 换个 id 下载」「远端改了没同步」这些最容易错的分支钉住。
 */
class CloudInstallStateTest {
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

    @Test
    fun installedByIdWhenDownloadedWithSameStableId() {
        val state = CloudInstallState(downloadedIds = setOf(cloudRule.stableId()))

        assertTrue(cloudRule.isInstalledIn(state))
        // id 对得上、hash 也一样：既不是「待办」，也不是「过期」
        assertFalse(cloudRule.isOutdatedIn(state))
        assertFalse(cloudRule.isPendingIn(state))
    }

    @Test
    fun missingLocalHashIsNotOutdated() {
        // 老版本下载的规则没进 hash 账本：没有证据就不能说仓库里改过
        val state = CloudInstallState(downloadedIds = setOf(cloudRule.stableId()))

        assertFalse(cloudRule.isOutdatedIn(state))
    }

    @Test
    fun changedHashIsOutdated() {
        val state = CloudInstallState(
            downloadedIds = setOf(cloudRule.stableId()),
            installedHashes = mapOf(cloudRule.stableId() to "old"),
        )

        assertTrue(cloudRule.isOutdatedIn(state))
        assertTrue(cloudRule.isPendingIn(state))
    }

    @Test
    fun installedByContentWhenRuleCameFromImportBundle() {
        // 规则包导入的同名规则 id 不是 cloud_ 开头，只比 id 会把它判成没装
        val state = CloudInstallState(
            downloadedIds = setOf("local-imported-id"),
            installedKeys = setOf(cloudRule.ruleNameKey()),
        )

        assertTrue(cloudRule.isInstalledIn(state))
        assertFalse(cloudRule.isPendingIn(state))
    }

    @Test
    fun downloadedRuleWithNewerRemoteHashIsOutdatedAndPending() {
        val state = CloudInstallState(
            downloadedIds = setOf(cloudRule.stableId()),
            installedHashes = mapOf(cloudRule.stableId() to "old"),
        )

        assertTrue(cloudRule.isOutdatedIn(state))
        // 「有更新」也算待办，否则「下载全部」会显示 0 却还有活没干
        assertTrue(cloudRule.isPendingIn(state))
    }

    @Test
    fun smsPackIsJudgedByPackLedgerNotByRules() {
        val pack = rule(name = "验证码通用", packageName = "", fileName = "sms.json", folder = "sms")
        assertTrue(pack.isSmsPack())

        val withoutPack = CloudInstallState()
        assertTrue(pack.isPendingIn(withoutPack))

        val withPack = CloudInstallState(
            smsPacks = mapOf(
                pack.stableId() to SmsPack(
                    stableId = pack.stableId(),
                    name = pack.name,
                    keywords = listOf("验证码"),
                ),
            ),
        )
        assertTrue(withPack.hasSmsPack(pack))
        assertFalse(pack.isPendingIn(withPack))
    }

    @Test
    fun disabledLocallyOnlyWhenDownloadedAndNotEnabled() {
        val ruleId = cloudRule.stableId()
        val disabled = CloudInstallState(
            downloadedIds = setOf(ruleId),
            enabledIds = emptySet(),
        )
        assertTrue(cloudRule.isDisabledLocallyIn(disabled))

        val enabled = disabled.copy(enabledIds = setOf(ruleId))
        assertFalse(cloudRule.isDisabledLocallyIn(enabled))

        // 没装过的规则不算「本地停用」：那只是没下过
        assertFalse(cloudRule.isDisabledLocallyIn(CloudInstallState()))
    }
}