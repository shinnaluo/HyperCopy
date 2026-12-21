package io.github.hypercopy.data.block

/** 新增规则 / 白名单时可能被拒的原因。 */
enum class BlockDraftError {
    /** 什么都没填，或者填的号码里一个数字都没有。 */
    Empty,

    /** 号码 / 号段里混进了数字以外的字符。 */
    NotDigits,

    /** 号码 / 号段太短：两三位的前缀会把整段号码一起拦掉。 */
    TooShort,

    /** 正则写错了（少括号、用了不支持的语法）。 */
    BadRegex,

    /** 已经有一条一模一样的规则了。 */
    Duplicate,
}

/**
 * 拦截规则的新增 / 删除 / 开关，全部是纯函数。
 *
 * 抽出来是因为这里最容易出错的两件事都不是「画界面」：号码归一（`+86`、空格、横线）
 * 和重复判定。放在 Activity 里就只能靠手点验证，放在这里可以直接单测。
 */
object SmsBlockDraft {

    /** 号码 / 号段最短几位。三位以下的前缀会把整段号码连坐，直接拒掉。 */
    private const val MIN_PREFIX_LENGTH = 3

    /** 号码、号段归一成纯数字（走 [SmsBlockMatcher.normalizeSender]）；正则只去首尾空白。 */
    fun normalize(target: BlockTarget, raw: String): String = when (target) {
        BlockTarget.Sender, BlockTarget.Segment -> SmsBlockMatcher.normalizeSender(raw)
        BlockTarget.SenderRegex, BlockTarget.ContentRegex -> raw.trim()
    }

    /** 校验一条待添加的规则；返回 null 表示可以加。 */
    fun validate(config: SmsBlockConfig, target: BlockTarget, raw: String): BlockDraftError? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return BlockDraftError.Empty
        val pattern = normalize(target, trimmed)
        when (target) {
            BlockTarget.Sender, BlockTarget.Segment -> {
                // 归一之后还要能对上原文：`1069abc` 归一成 `1069` 会被静默接受，
                // 用户以为填的是那个带字母的号，实际规则比他想宽得多
                if (trimmed.any { !it.isDigit() && it != '+' && it != '-' && it != ' ' }) {
                    return BlockDraftError.NotDigits
                }
                if (pattern.length < MIN_PREFIX_LENGTH) return BlockDraftError.TooShort
            }
            BlockTarget.SenderRegex, BlockTarget.ContentRegex -> {
                if (SmsBlockMatcher.regex(pattern) == null) return BlockDraftError.BadRegex
            }
        }
        val duplicated = config.rules.any {
            it.target == target && normalize(target, it.pattern) == pattern
        }
        return if (duplicated) BlockDraftError.Duplicate else null
    }

    /** 加一条规则；校验不过返回 null，调用方据此提示，不要静默吞掉。 */
    fun addRule(
        config: SmsBlockConfig,
        id: String,
        target: BlockTarget,
        raw: String,
        action: BlockAction,
    ): SmsBlockConfig? {
        if (validate(config, target, raw) != null) return null
        val rule = SmsBlockRule(
            id = id,
            target = target,
            pattern = normalize(target, raw),
            action = action,
        )
        return config.copy(rules = config.rules + rule)
    }

    fun removeRule(config: SmsBlockConfig, id: String): SmsBlockConfig =
        config.copy(rules = config.rules.filterNot { it.id == id })

    fun setRuleEnabled(config: SmsBlockConfig, id: String, enabled: Boolean): SmsBlockConfig =
        config.copy(rules = config.rules.map { if (it.id == id) it.copy(enabled = enabled) else it })

    fun setEnabled(config: SmsBlockConfig, enabled: Boolean): SmsBlockConfig = config.copy(enabled = enabled)

    /**
     * 白名单只收纯号码 / 号段。
     *
     * 白名单是「宁可多放，也不要误拦」的那一侧，所以这里不做正则：一条写错的正则会
     * 让一批号码被放行，而用户看不出是哪条规则干的。
     */
    fun addWhitelist(config: SmsBlockConfig, raw: String): SmsBlockConfig? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.any { !it.isDigit() && it != '+' && it != '-' && it != ' ' }) return null
        val entry = SmsBlockMatcher.normalizeSender(trimmed)
        if (entry.length < MIN_PREFIX_LENGTH) return null
        if (config.whitelist.any { SmsBlockMatcher.normalizeSender(it) == entry }) return null
        return config.copy(whitelist = config.whitelist + entry)
    }

    fun removeWhitelist(config: SmsBlockConfig, entry: String): SmsBlockConfig =
        config.copy(whitelist = config.whitelist.filterNot { it == entry })
}
