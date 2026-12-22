package io.github.hypercopy.mail

import io.github.hypercopy.data.mail.MailHintRules

/**
 * 「这条邮件通知值不值得动手」的判据。
 *
 * 通知监听原来的逻辑是：正文里没有数字，就去 OCR 通知自带的大图，认不出再催一次 IMAP。
 * 问题是营销邮件几乎每条都符合「没有数字」——促销图、新品海报、发票通知，全都会被拉去跑
 * ML Kit（几百毫秒到几秒）再顺手拨一次 IMAP。一天十几封广告，等于十几轮白干。
 *
 * 现在按三个字段分别判，不再把发件人、主题、摘要拼成一大串一起匹配——拼在一起等于放水：
 * 发件人叫「XX 验证中心」的话，它发的每封营销邮件都会被当成发码邮件。
 *
 * - [MailHint.Strong]：主题里就写着「验证码 / verification code」这类词，几乎可以确定在发码；
 * - [MailHint.Weak]：只写到「登录 / 安全提醒 / sign-in」这类间接说法，值得收一次信看看；
 * - [MailHint.None]：不像发码，交给定时轮询兜底。
 *
 * 弱词还要过一道负向词否决：主题里带着「促销 / 领券 / 退订 / invoice」的，八成是营销，
 * 哪怕同时出现「账户」「security」也不该触发收信。
 *
 * 三组词本身不再写在这里：词表由 [io.github.hypercopy.data.mail.MailHintStore] 持久化，
 * 云端仓库的 `mail/hints.json` 可以整份覆盖（加词不必发版）。本类的所有判定都把词表当参数收，
 * 缺省用 [MailHintRules.Default]（内置打底），这样日志、单测这些拿不到 Context 的地方照旧能用。
 */
internal object MailIntent {

    /** 一条通知值不值得往下走。 */
    enum class MailHint {
        /** 主题明确在发码：可以动 OCR、可以立刻收信。 */
        Strong,

        /** 主题像是账号/安全类邮件：值得收一次信，但不值得动 OCR。 */
        Weak,

        /** 不像发码：不催收信、不动 OCR。 */
        None,
    }

    /**
     * 这条通知值不值得往下走。
     *
     * @param subject 主题行（邮件 App 的通知正文位，通常就是「主题 + 首行摘要」）
     * @param sender 发件人（通知标题位）
     * @param rules 当前生效的词表；缺省用内置那份
     */
    fun hintOf(
        subject: CharSequence?,
        sender: CharSequence?,
        rules: MailHintRules = MailHintRules.Default,
    ): MailHint {
        val subjectText = subject?.toString().orEmpty()
        val senderText = sender?.toString().orEmpty()
        // 强词两个字段都认：发件人写着“XX 验证服务”的时候，它发的确实可能是码
        if (hasCodeIntent(subjectText, rules) || hasCodeIntent(senderText, rules)) return MailHint.Strong
        // 弱词只认主题：发件人叫「Microsoft 帐户团队」不代表这封在发码，拿它放水等于白判
        if (subjectText.isNotBlank() && shouldPoll(subjectText, rules) && !isNoise(subjectText, rules)) {
            return MailHint.Weak
        }
        return MailHint.None
    }

    /**
     * 这段文本像不像发码——强词或弱词命中都算。
     *
     * 保留单参数版本：日志、诊断页这些「只看一段文本」的地方还在用。
     */
    fun shouldPoll(text: CharSequence?, rules: MailHintRules = MailHintRules.Default): Boolean {
        if (text.isNullOrBlank()) return false
        if (hasCodeIntent(text, rules)) return true
        val lower = text.toString().lowercase()
        // 词表已被清空（云端包空、用户删光）时不能让 shouldPoll 全 false，退回内置兜底
        val weak = rules.weak.ifEmpty { MailHintRules.Default.weak }
        return weak.any { lower.contains(it) }
    }

    /**
     * 这封是不是「代码托管 / 持续集成的通知」（构建失败、PR、Issue 之类）。
     *
     * CI 邮件的主题里几乎都带一个 commit 短哈希，形状和 7 位字母数字验证码一模一样：
     * `[owner/repo] Run failed: Build - ci/xxx (03716b4)`。规则库里「开发者平台」那条
     * 认 GitHub 关键词、允许 6-8 位字母数字，于是提交号被当成码复制、还进了活动记录。
     *
     * [SmsCodeGuards.looksLikeShortHash] 挡的是「形状」，这里挡的是「语境」：
     * 一封明写着构建失败的邮件，本来就不该被当成发码邮件处理。两层各管一头，
     * 少一层都可能从别的路径漏过去（规则库命中时形状那层会被用户的规则绕开）。
     */
    fun isWorkNotice(text: CharSequence?): Boolean {
        if (text.isNullOrBlank()) return false
        val lower = text.toString().lowercase()
        return WORK_NOTICE_HINTS.any { lower.contains(it) }
    }

    /**
     * 只收「只有这种通知才会出现的措辞」。
     *
     * 没有放「build」「deploy」「commit」这种单词：它们会出现在正经的验证码邮件里
     * （「用此验证码登录后在 Build 页面确认」），误杀代价比漏放一条大。
     */
    private val WORK_NOTICE_HINTS = listOf(
        "run failed", "run started", "workflow run", "all jobs have failed",
        "pull request #", "merged pull request", "review requested",
        "issue #", "checks failed", "github actions",
    )

    /** 这段文本像不像营销 / 账单 / 物流：用来否决弱词。 */
    fun isNoise(text: CharSequence?, rules: MailHintRules = MailHintRules.Default): Boolean {
        if (text.isNullOrBlank()) return false
        val lower = text.toString().lowercase()
        return rules.negative.any { lower.contains(it) }
    }

    /**
     * 正文（或标题）里有没有「发码」的意图。
     *
     * 大小写不敏感；中文不分大小写，英文统一 `lowercase` 后比。
     */
    fun hasCodeIntent(text: CharSequence?, rules: MailHintRules = MailHintRules.Default): Boolean {
        if (text.isNullOrBlank()) return false
        val lower = text.toString().lowercase()
        val strong = rules.strong.ifEmpty { MailHintRules.Default.strong }
        return strong.any { lower.contains(it) }
    }
}
