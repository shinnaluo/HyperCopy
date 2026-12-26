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

    /**
     * 这条落点最终要打开的地址。
     *
     * 用来判断「岛上挂着的这条和这次的落点是不是同一个」——同一个链接被 App 用不同包装
     * 连写两次剪贴板时，只有地址这一层能认出是同一件事。Intent 不走 data 就是 null，
     * 那属于说不清，按「不是同一条」处理。
     */
    val targetUrl: String?

    /**
     * @param smallWindow 规则里配了「用小窗打开」：落点启动时优先 freeform，失败退回全屏。
     *   系统链接这类没有规则来源的落点永远是全屏。
     */
    data class IntentJump(
        override val title: String,
        val intent: Intent,
        override val packageName: String = intent.`package` ?: intent.component?.packageName.orEmpty(),
        override val ruleId: String? = null,
        val smallWindow: Boolean = false,
    ) : PendingJump {
        override val targetUrl: String? get() = intent.data?.toString()
    }

    data class WebViewJump(
        override val title: String,
        val url: String,
        override val packageName: String,
        override val ruleId: String? = null,
        val smallWindow: Boolean = false,
    ) : PendingJump {
        override val targetUrl: String? get() = url
    }

    data class SystemLinkJump(
        override val title: String,
        val url: String,
        val userId: Int,
        override val packageName: String,
        override val ruleId: String? = null,
    ) : PendingJump {
        override val targetUrl: String? get() = url
    }
}
