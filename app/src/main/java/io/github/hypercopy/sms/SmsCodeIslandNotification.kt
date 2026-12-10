package io.github.hypercopy.sms

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Bundle
import io.github.hypercopy.R
import io.github.hypercopy.island.MiuiIslandParam

/**
 * 把验证码通知做成小米超级岛（焦点通知）：左边应用图标 + 号码/签名，中间是验证码，
 * 右边一个「复制」按钮。
 *
 * 参数结构由 [MiuiIslandParam] 统一生成，和剪贴板跳转那套只差文案与右侧图标。
 * 第三方应用发焦点通知会被 xmsf 拦，必要时由调用方套
 * [io.github.hypercopy.clipboard.privileged.MiuiXmsfNetworkBlocker]。
 */
object SmsCodeIslandNotification {
    private const val ACTION_KEY = "miui.focus.action_sms_code_copy"
    private const val PIC_COPY = "miui.focus.pic_copy_right"

    /**
     * @param source 短信签名或号码，显示在验证码前面当出处
     * @param hint 验证码后面那句提示，例如「点右侧复制」
     * @param ticker 岛上那句类型标签（「验证码」/「Code」），从资源取，别写死中文
     */
    fun apply(
        context: Context,
        notification: Notification,
        code: String,
        source: String,
        hint: String,
        copyActionTitle: String,
        ticker: String,
        copyPendingIntent: PendingIntent,
    ) {
        val actions = Bundle().apply {
            putParcelable(
                ACTION_KEY,
                MiuiIslandParam.action(context, R.drawable.ic_copy, copyActionTitle, copyPendingIntent),
            )
        }
        val pics = Bundle().apply {
            putParcelable(MiuiIslandParam.PIC_APP_ICON, moduleIcon(context))
            putParcelable(PIC_COPY, Icon.createWithResource(context, R.drawable.ic_copy))
        }
        val param = MiuiIslandParam.build(
            ticker = ticker,
            bigTitle = code,
            bigFrontTitle = source,
            bigContent = hint,
            rightPic = PIC_COPY,
            iconTextTitle = code,
            iconTextContent = source,
            baseTitle = "$ticker $code",
            baseContent = source,
            shareTitle = code,
            actions = listOf(MiuiIslandParam.Action(ACTION_KEY, copyActionTitle)),
        )
        MiuiIslandParam.attach(notification, actions, pics, param)
    }

    private fun moduleIcon(context: Context): Icon {
        val iconRes = context.applicationInfo.icon.takeIf { it != 0 } ?: android.R.drawable.ic_menu_upload
        return Icon.createWithResource(context, iconRes)
    }
}