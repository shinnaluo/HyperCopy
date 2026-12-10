package io.github.hypercopy.sms

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Bundle
import io.github.hypercopy.R
import org.json.JSONArray
import org.json.JSONObject

/**
 * 把验证码通知做成小米超级岛（焦点通知）：左边应用图标 + 号码/签名，中间是验证码，
 * 右边一个「复制」按钮。
 *
 * 参数结构和剪贴板跳转那套（[io.github.hypercopy.clipboard.jump.MiuiSuperIslandNotification]）
 * 完全一致，只是动作换成「复制」，右侧图标换成复制图标。第三方应用发焦点通知会被
 * xmsf 拦，必要时由调用方套 [io.github.hypercopy.clipboard.privileged.MiuiXmsfNetworkBlocker]。
 */
object SmsCodeIslandNotification {
    private const val ACTION_KEY = "miui.focus.action_sms_code_copy"
    private const val PIC_APP_ICON = "miui.focus.pic_app_icon"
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
        val extras = Bundle()
        extras.putBundle("miui.focus.actions", actionBundle(context, copyActionTitle, copyPendingIntent))
        extras.putBundle("miui.focus.pics", pictureBundle(context))
        notification.extras.putAll(extras)
        notification.extras.putString(
            "miui.focus.param",
            islandParams(code = code, source = source, hint = hint, actionTitle = copyActionTitle, ticker = ticker),
        )
    }

    private fun actionBundle(
        context: Context,
        title: String,
        pendingIntent: PendingIntent,
    ): Bundle {
        val actions = Bundle()
        val action = Notification.Action.Builder(
            Icon.createWithResource(context, R.drawable.ic_copy),
            title,
            pendingIntent,
        ).build()
        actions.putParcelable(ACTION_KEY, action)
        return actions
    }

    private fun pictureBundle(context: Context): Bundle {
        val pics = Bundle()
        pics.putParcelable(PIC_APP_ICON, moduleIcon(context))
        pics.putParcelable(PIC_COPY, Icon.createWithResource(context, R.drawable.ic_copy))
        return pics
    }

    private fun moduleIcon(context: Context): Icon {
        val iconRes = context.applicationInfo.icon.takeIf { it != 0 } ?: android.R.drawable.ic_menu_upload
        return Icon.createWithResource(context, iconRes)
    }

    private fun islandParams(
        code: String,
        source: String,
        hint: String,
        actionTitle: String,
        ticker: String,
    ): String {
        val actionArray = JSONArray().put(
            JSONObject()
                .put("type", 2)
                .put("action", ACTION_KEY)
                .put("actionTitle", actionTitle)
                .put("actionIntentType", 1)
                .put("actionBgColor", "#E0E0E0"),
        )
        val actionParams = JSONObject()
            .put("protocol", 3)
            .put("business", "code")
            .put("updatable", true)
            .put("ticker", ticker)
            .put("enableFloat", true)
            .put("isShowNotification", true)
            .put("islandFirstFloat", true)
            .put("tickerPic", PIC_APP_ICON)
            .put(
                "param_island",
                JSONObject()
                    .put("islandProperty", 1)
                    .put("islandPriority", 2)
                    .put("islandOrder", false)
                    .put("dismissIsland", false)
                    .put("maxSize", false)
                    .put("needCloseAnimation", true)
                    .put(
                        "bigIslandArea",
                        JSONObject()
                            .put(
                                "imageTextInfoLeft",
                                JSONObject()
                                    .put("type", 1)
                                    .put(
                                        "picInfo",
                                        JSONObject()
                                            .put("type", 1)
                                            .put("pic", PIC_APP_ICON),
                                    )
                                    .put(
                                        "miui.focus.paramtextInfo",
                                        JSONObject()
                                            .put("frontTitle", source)
                                            .put("title", code)
                                            .put("content", hint)
                                            .put("useHighLight", false),
                                    ),
                            )
                            .put(
                                "picInfo",
                                JSONObject()
                                    .put("type", 1)
                                    .put("pic", PIC_COPY),
                            ),
                    )
                    .put(
                        "smallIslandArea",
                        JSONObject().put(
                            "picInfo",
                            JSONObject()
                                .put("type", 1)
                                .put("pic", PIC_APP_ICON)
                                .put("loop", false)
                                .put("autoplay", false)
                                .put("number", 0),
                        ),
                    )
                    .put(
                        "shareData",
                        JSONObject().put("title", code),
                    ),
            )
            .put(
                "iconTextInfo",
                JSONObject()
                    .put(
                        "animIconInfo",
                        JSONObject()
                            .put("type", 0)
                            .put("src", PIC_APP_ICON)
                            .put("loop", true)
                            .put("autoplay", true),
                    )
                    .put("title", code)
                    .put("content", source),
            )
            .put(
                "baseInfo",
                JSONObject()
                    .put("title", "$ticker $code")
                    .put("content", source)
                    .put("type", 2),
            )
            .put("actions", actionArray)
        return JSONObject()
            .put("isShowNotification", true)
            .put("param_v2", actionParams)
            .toString()
    }
}