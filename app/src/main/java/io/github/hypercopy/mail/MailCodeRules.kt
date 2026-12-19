package io.github.hypercopy.mail

import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.sms.SmsCodeExtractor

/**
 * 邮件这条链路上「这段文字里有没有码」的唯一口径。
 *
 * 派发侧的提取（[io.github.hypercopy.sms.SmsCodeDispatcher.handle]）用的是用户在设置页配的
 * 关键词和自定义正则；而 OCR 之前那句「正文已经能取到码就别再认图」以前直接调
 * `SmsCodeExtractor.extract(base)`，走的是内置默认词表。两边口径不同就会互相打脸：
 *
 * - 用户把关键词换成「校验码」：正文里明明有码，默认词表认不出来，照样去跑一遍 OCR
 *   （慢，还可能把图上的字错当成码）；
 * - 用户自定义的正则比默认更严：默认词表能从正文捞出一个「像码」的东西就跳过 OCR，
 *   结果派发侧按严格正则取不到，这封邮件彻底白跑。
 *
 * 收成一个对象，判断和派发取同一份规则，别再各自拼参数。
 */
internal class MailCodeRules(
    private val keywords: List<String>,
    private val pattern: Regex?,
) {
    fun extract(text: String, digitsOnly: Boolean = false): String? =
        SmsCodeExtractor.extract(text, keywords, pattern, digitsOnly)

    companion object {
        fun of(settings: SettingsRepository): MailCodeRules = MailCodeRules(
            keywords = SmsCodeExtractor.parseKeywords(settings.readSmsCodeKeywords()),
            pattern = SmsCodeExtractor.parsePattern(settings.readSmsCodePattern()),
        )
    }
}
