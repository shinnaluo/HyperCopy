package io.github.hypercopy.clipboard.jump

import android.content.Intent

sealed interface PendingJump {
    val title: String
    val packageName: String

    /**
     * 这条落点来自哪条规则。
     *
     * 带着它才能「真跳成功时记一次使用频率」：点击岛上的按钮、在候选页挑一条，
     * 走的都是 [PendingJumpCoordinator.confirm]，那里拿不到规则上下文，只能靠这里带过去。
     * 系统链接这类没有规则来源的落点就是 null。
     */
    val ruleId: String?

    data class IntentJump(
        override val title: String,
        val intent: Intent,
        override val packageName: String = intent.`package` ?: intent.component?.packageName.orEmpty(),
        override val ruleId: String? = null,
    ) : PendingJump

    data class WebViewJump(
        override val title: String,
        val url: String,
        override val packageName: String,
        override val ruleId: String? = null,
    ) : PendingJump

    data class SystemLinkJump(
        override val title: String,
        val url: String,
        val userId: Int,
        override val packageName: String,
        override val ruleId: String? = null,
    ) : PendingJump
}