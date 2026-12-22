package io.github.hypercopy.ui.pages.rules

import androidx.annotation.StringRes
import io.github.hypercopy.R

/**
 * 规则页顶层的三种规则。
 *
 * 以前「规则」这一页只装跳转规则，验证码规则库和短信拦截规则各自挂在设置里，
 * 用户看不出这三件事其实是同一层的东西：都在决定模块碰到什么内容时怎么办。
 * 现在它们在同一个页面里并排，改哪一类都不用先想「这条规则藏在哪个设置项下面」。
 */
enum class RuleViewKind(@StringRes val labelRes: Int) {
    /** 剪贴板里的链接 / 地址要跳到哪个 App。 */
    Jump(R.string.rule_view_jump),

    /** 一条短信里哪一段才算验证码。 */
    SmsCode(R.string.rule_view_sms_code),

    /** 哪些短信直接拦掉、哪些走白名单、哪些要脱敏。 */
    Block(R.string.rule_view_block),
}

/** 分区顺序固定：跳转在最前（用得最多），拦截在最后。 */
internal val RuleViewKinds = listOf(
    RuleViewKind.Jump,
    RuleViewKind.SmsCode,
    RuleViewKind.Block,
)
