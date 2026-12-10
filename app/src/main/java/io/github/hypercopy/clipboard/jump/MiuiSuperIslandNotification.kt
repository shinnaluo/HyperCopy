package io.github.hypercopy.clipboard.jump

import android.app.Notification
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Bundle
import io.github.hypercopy.AppIconCache
import io.github.hypercopy.R
import io.github.hypercopy.island.MiuiIslandParam

/**
 * 剪贴板跳转的超级岛样式。
 *
 * 参数结构由 [MiuiIslandParam] 统一生成；这里只决定「用哪个应用图标、右侧箭头、
 * 几个跳转按钮」。文案（类型标签、中间那行「跳转」）由调用方从资源传进来。
 */
object MiuiSuperIslandNotification {
    private const val ACTION_JUMP_PREFIX = "miui.focus.action_jump_"
    private const val PIC_ARROW_RIGHT = "miui.focus.pic_arrow_right"

    fun apply(
        context: Context,
        notification: Notification,
        title: String,
        content: String,
        packageName: String,
        jumpActions: List<PendingJumpCoordinator.JumpAction>,
        ticker: String,
        centerTitle: String,
    ) {
        val actions = Bundle()
        jumpActions.forEachIndexed { index, jumpAction ->
            actions.putParcelable(
                actionKey(index),
                MiuiIslandParam.action(context, android.R.drawable.ic_menu_view, jumpAction.title, jumpAction.pendingIntent),
            )
        }
        val pics = Bundle().apply {
            putParcelable(MiuiIslandParam.PIC_APP_ICON, appIcon(context, packageName))
            putParcelable(PIC_ARROW_RIGHT, Icon.createWithResource(context, R.drawable.ic_arrow_right))
        }
        val param = MiuiIslandParam.build(
            ticker = ticker,
            bigTitle = centerTitle,
            bigFrontTitle = title,
            bigContent = content,
            rightPic = PIC_ARROW_RIGHT,
            iconTextTitle = title,
            iconTextContent = content,
            baseTitle = title,
            baseContent = content,
            shareTitle = title,
            actions = jumpActions.mapIndexed { index, jumpAction ->
                MiuiIslandParam.Action(actionKey(index), jumpAction.title)
            },
            asTextButtons = jumpActions.size > 1,
        )
        MiuiIslandParam.attach(notification, actions, pics, param)
    }

    private fun appIcon(context: Context, packageName: String): Icon {
        AppIconCache.loadNow(context, packageName)?.let { return Icon.createWithBitmap(it) }
        val moduleIcon = context.applicationInfo.icon.takeIf { it != 0 } ?: android.R.drawable.ic_menu_upload
        return Icon.createWithResource(context, moduleIcon)
    }

    private fun actionKey(index: Int): String = "$ACTION_JUMP_PREFIX$index"
}