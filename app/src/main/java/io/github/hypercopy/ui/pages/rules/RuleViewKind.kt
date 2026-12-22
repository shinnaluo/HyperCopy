package io.github.hypercopy.ui.pages.rules

import androidx.annotation.StringRes
import io.github.hypercopy.R

/**
 * 规则页顶层的四类规则。
 *
 * 以前「规则」这一页只装跳转规则，验证码规则库、短信拦截规则、邮箱标题判据各自挂在设置里，
 * 用户看不出这几件事其实是同一层的东西：都在决定模块碰到什么内容时怎么办。
 * 现在它们在同一个页面里并排，改哪一类都不用先想「这条规则藏在哪个设置项下面」。
 */
enum class RuleViewKind(@StringRes val labelRes: Int) {
    /** 剪贴板里的链接 / 地址要跳到哪个 App。 */
    CopyJump(R.string.rule_view_jump),

    /** 一条短信里哪一段才算验证码。 */
    CodeExtract(R.string.rule_view_sms_code),

    /** 哪些短信直接拦掉、哪些走白名单、哪些要脱敏。 */
    SmsBlock(R.string.rule_view_block),

    /** 邮件标题里出现哪些词才值得去收一次信。 */
    MailExtract(R.string.rule_view_mail),
}

/**
 * 分区顺序固定：复制跳转在最前（用得最多），邮箱提取在最后。
 *
 * 前三档是短信那条链路（跳转 / 取码 / 拦截），第四档是邮箱链路里唯一需要用户调的部分；
 * 邮箱的正文取码规则和短信共用一套，不在这里重复开一档。
 */
internal val RuleViewKinds = listOf(
    RuleViewKind.CopyJump,
    RuleViewKind.CodeExtract,
    RuleViewKind.SmsBlock,
    RuleViewKind.MailExtract,
)
