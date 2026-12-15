package io.github.hypercopy.ui.pages.rules

import io.github.hypercopy.data.rules.CloudRule
import io.github.hypercopy.data.rules.RuleConfig
import io.github.hypercopy.data.rules.SmsPack
import io.github.hypercopy.ui.components.RulePageCategory
import io.github.hypercopy.ui.components.folderName

/**
 * 「这条云端规则在本地是什么状态」需要的四本账，一次读齐。
 *
 * 以前这是页面里四个独立 state（downloadedIds / installedKeys / installedHashes / smsPacks），
 * 每次刷新都要挨个赋值，判断函数写在 composable 里靠闭包取；现在收成一个不可变快照，
 * 判断逻辑也搬到文件级，列表抽出去之后仍然是一份数据。
 */
internal data class CloudInstallState(
    val downloadedIds: Set<String> = emptySet(),
    val installedKeys: Set<String> = emptySet(),
    val installedHashes: Map<String, String> = emptyMap(),
    val smsPacks: Map<String, SmsPack> = emptyMap(),
    /** 本地处于启用状态的规则 id：云端列表据此标出「装过但被停用」。 */
    val enabledIds: Set<String> = emptySet(),
    /** 同上，但按「包名 + 名字主干」记一份：规则包导入的规则 id 不是 cloud_ 开头。 */
    val enabledKeys: Set<String> = emptySet(),
) {
    /** 短信关键词包没有「已安装规则」可对，单独记一本账。 */
    fun hasSmsPack(rule: CloudRule): Boolean = rule.stableId() in smsPacks
}

internal fun CloudRule.stableId(): String = "cloud_${folder}_${fileNameWithoutExt()}"

internal fun CloudRule.isSmsPack(): Boolean = folder == RulePageCategory.Sms.folderName()

/** 本地已经有同一条规则：要么 id 对得上，要么「包名 + 名字主干」对得上。 */
internal fun CloudRule.isInstalledIn(state: CloudInstallState): Boolean =
    stableId() in state.downloadedIds || ruleNameKey() in state.installedKeys

/**
 * 本地装了这条、但那条是停用状态：云端显示「已安装」会让人以为它在生效。
 *
 * 两条「已安装」路径都要覆盖：云端下载的按 id 查启用账，规则包导入的按名字主干查。
 * 只比 id 会让导入来的那批停用了也照样显示「已安装」。
 */
internal fun CloudRule.isDisabledLocallyIn(state: CloudInstallState): Boolean {
    if (isSmsPack()) return false
    val id = stableId()
    if (id in state.downloadedIds) return id !in state.enabledIds
    val key = ruleNameKey()
    if (key in state.installedKeys) return key !in state.enabledKeys
    return false
}

/**
 * 远端 hash 和本地记的不一致 = 这条规则仓库里改过了。
 *
 * 本地账本里没有这条的 hash 时按「没改过」算：老版本下载的规则没记过 hash，
 * 一律当成过期会让整个列表常年挂着「有更新」，比漏一次更新更烦人。
 */
internal fun CloudRule.isOutdatedIn(state: CloudInstallState): Boolean {
    if (hash.isBlank()) return false
    val id = stableId()
    if (id !in state.downloadedIds) return false
    val localHash = state.installedHashes[id] ?: return false
    return localHash != hash
}

/** 还没装，或者装了但远端改过——两种都算「点一下有活干」。 */
internal fun CloudRule.isPendingIn(state: CloudInstallState): Boolean =
    (if (isSmsPack()) !state.hasSmsPack(this) else !isInstalledIn(state)) || isOutdatedIn(state)

/**
 * 规则名的比对主干：包名 + 去掉「（云取）」「(云下载)」这类括号备注的名字。
 *
 * 云端规则名是「115分享链接」，本地从规则包导入的同一条叫「115分享链接（云取）」，
 * 直接比名字必然对不上，用户就会看到「已装却提示安装」。
 */
private fun nameKeyOf(name: String, packageName: String): String =
    packageName + "|" + name.substringBefore('（').substringBefore('(').trim().lowercase()

internal fun CloudRule.ruleNameKey(): String = nameKeyOf(name, packageName)

internal fun RuleConfig.ruleNameKey(): String = nameKeyOf(name, target.packageName)
/**
 * 一条云端规则在本地状态的快照。
 *
 * 列表一屏几十条，以前每张卡片都要在组合里分别调三个判断函数，每个函数内部再拼一遍
 * `stableId()` 字符串。这里一次性算完，列表只读结果。
 */
internal data class CloudRuleView(
    val installed: Boolean = false,
    val outdated: Boolean = false,
    val disabledLocally: Boolean = false,
    val pending: Boolean = false,
    val smsPackAdded: Boolean = false,
    val smsKeywordCount: Int = 0,
)

internal fun CloudRule.view(state: CloudInstallState): CloudRuleView {
    val id = stableId()
    val sms = isSmsPack()
    if (sms) {
        val pack = state.smsPacks[id]
        return CloudRuleView(
            // 短信包的「装上没」就是关键词账本里有没有这一包，和规则账本无关
            installed = pack != null,
            smsPackAdded = pack != null,
            smsKeywordCount = pack?.keywords?.size ?: 0,
            pending = pack == null,
        )
    }
    val key = ruleNameKey()
    val downloaded = id in state.downloadedIds
    val installed = downloaded || key in state.installedKeys
    val outdated = hash.isNotBlank() && downloaded && state.installedHashes[id]?.let { it != hash } == true
    val disabledLocally = when {
        downloaded -> id !in state.enabledIds
        key in state.installedKeys -> key !in state.enabledKeys
        else -> false
    }
    return CloudRuleView(
        installed = installed,
        outdated = outdated,
        disabledLocally = disabledLocally,
        pending = !installed || outdated,
    )
}
