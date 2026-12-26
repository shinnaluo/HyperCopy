package io.github.hypercopy.mail

import io.github.hypercopy.data.rules.SmsCodeRule
import io.github.hypercopy.data.rules.SmsCodeRuleEngine
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.sms.SmsCodeExtractor

/**
 * 邮件这条链路上「这段文字里有没有码」的唯一口径。
 *
 * 派发侧的提取（[io.github.hypercopy.sms.SmsCodeDispatcher.handle]）用的是两步：
 * 先走验证码规则库（[SmsCodeRuleEngine]，专项规则优先），认不出再退回
 * 用户在设置页配的关键词和自定义正则。而 OCR 之前那句「正文已经能取到码就别再认图」
 * 以前只做了第二步的一半，两边口径不同就会互相打脸：
 *
 * - 用户把关键词换成「校验码」：正文里明明有码，默认词表认不出来，照样去跑一遍 OCR
 *   （慢，还可能把图上的字错当成码）；
 * - 用户自定义的正则比默认更严：默认词表能从正文捞出一个「像码」的东西就跳过 OCR，
 *   结果派发侧按严格正则取不到，这封邮件彻底白跑；
 * - 规则库里某条专项规则（银行 / 运营商 / 开发者平台）认得出、但关键词表认不出的写法：
 *   派发侧其实已经拿到码了，判断这一步却说「没有」，白跑一遍 OCR。
 *
 * 收成一个对象，判断和派发取同一份规则、同一个顺序，别再各自拼参数。
 * 注意 OCR 结果那条路只用 [extract]（且 `digitsOnly`）：图上认出来的字母不可信，
 * 规则库那套形状判据套在 OCR 文本上没有意义。
 */
internal class MailCodeRules(
    private val keywords: List<String>,
    private val pattern: Regex?,
    private val rules: List<SmsCodeRule> = emptyList(),
) {
    fun extract(text: String, digitsOnly: Boolean = false): String? =
        SmsCodeExtractor.extract(text, keywords, pattern, digitsOnly)

    /**
     * 这段文字里最终会被派发出去的那个码：规则库优先，取不到再退回关键词 + 自定义正则。
     *
     * 顺序必须和 [io.github.hypercopy.sms.SmsCodeDispatcher.handle] 一致——判断和派发用了
     * 两套优先级时，「这一步说有码」和「最后发出去的码」就可能不是同一个。
     */
    fun firstCode(text: String): String? {
        val byRules = runCatching { SmsCodeRuleEngine.match(text, rules)?.code }.getOrNull()
        return byRules ?: extract(text)
    }

    /** 「正文已经能取到码」，OCR 那道就跳过。 */
    fun hasCode(text: String): Boolean = firstCode(text) != null

    companion object {
        fun of(settings: SettingsRepository, rules: List<SmsCodeRule> = emptyList()): MailCodeRules =
            MailCodeRules(
                keywords = SmsCodeExtractor.parseKeywords(settings.readSmsCodeKeywords()),
                pattern = SmsCodeExtractor.parsePattern(settings.readSmsCodePattern()),
                rules = rules,
            )
    }
}
