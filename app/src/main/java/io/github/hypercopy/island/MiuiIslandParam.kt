package io.github.hypercopy.island

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Bundle
import org.json.JSONArray
import org.json.JSONObject

/**
 * 小米超级岛（焦点通知）参数构造器。
 *
 * 剪贴板跳转（[io.github.hypercopy.clipboard.jump.MiuiSuperIslandNotification]）和
 * 短信验证码（[io.github.hypercopy.sms.SmsCodeIslandNotification]）原来各写了一份
 * `param_v2`，结构 90% 相同，只差文案、左右两张图和「一个动作 / 两个文字按钮」。
 * 这里收成一份，两边只描述差异。
 */
object MiuiIslandParam {
    const val PIC_APP_ICON = "miui.focus.pic_app_icon"
    private const val KEY_ACTIONS = "miui.focus.actions"
    private const val KEY_PICS = "miui.focus.pics"
    private const val KEY_PARAM = "miui.focus.param"

    /** 岛上的一个动作；[background] 只在单按钮形态下生效，文字按钮不带底色。 */
    data class Action(val key: String, val title: String, val background: String? = "#E0E0E0")

    fun action(context: Context, iconRes: Int, title: String, pendingIntent: PendingIntent): Notification.Action {
        return Notification.Action.Builder(
            Icon.createWithResource(context, iconRes),
            title,
            pendingIntent,
        ).build()
    }

    /** 把动作、图片和参数挂到通知上，两个岛共用这一段。 */
    fun attach(notification: Notification, actions: Bundle, pics: Bundle, param: String) {
        val extras = Bundle()
        extras.putBundle(KEY_ACTIONS, actions)
        extras.putBundle(KEY_PICS, pics)
        notification.extras.putAll(extras)
        notification.extras.putString(KEY_PARAM, param)
    }

    fun writeParam(notification: Notification, param: String) {
        notification.extras.putString(KEY_PARAM, param)
    }

    fun build(
        ticker: String,
        bigTitle: String,
        bigFrontTitle: String,
        bigContent: String,
        rightPic: String,
        iconTextTitle: String,
        iconTextContent: String,
        baseTitle: String,
        baseContent: String,
        shareTitle: String,
        actions: List<Action>,
        asTextButtons: Boolean = false,
    ): String {
        val actionArray = JSONArray().apply {
            actions.take(if (asTextButtons) 2 else 1).forEach { action ->
                put(actionJson(action, action.background.takeUnless { asTextButtons }))
            }
        }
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
                    .put("bigIslandArea", bigIslandArea(bigTitle, bigFrontTitle, bigContent, rightPic))
                    .put("smallIslandArea", smallIslandArea())
                    .put("shareData", JSONObject().put("title", shareTitle)),
            )
            .put("iconTextInfo", iconTextInfo(iconTextTitle, iconTextContent))
            .put("baseInfo", JSONObject().put("title", baseTitle).put("content", baseContent).put("type", 2))
        if (asTextButtons) {
            actionParams.put("textButton", actionArray)
        } else {
            actionParams.put("actions", actionArray)
        }
        return JSONObject()
            .put("isShowNotification", true)
            .put("param_v2", actionParams)
            .toString()
    }

    private fun bigIslandArea(title: String, frontTitle: String, content: String, rightPic: String): JSONObject {
        return JSONObject()
            .put(
                "imageTextInfoLeft",
                JSONObject()
                    .put("type", 1)
                    .put("picInfo", JSONObject().put("type", 1).put("pic", PIC_APP_ICON))
                    .put(
                        "miui.focus.paramtextInfo",
                        JSONObject()
                            .put("frontTitle", frontTitle)
                            .put("title", title)
                            .put("content", content)
                            .put("useHighLight", false),
                    ),
            )
            .put("picInfo", JSONObject().put("type", 1).put("pic", rightPic))
    }

    private fun smallIslandArea(): JSONObject {
        return JSONObject().put(
            "picInfo",
            JSONObject()
                .put("type", 1)
                .put("pic", PIC_APP_ICON)
                .put("loop", false)
                .put("autoplay", false)
                .put("number", 0),
        )
    }

    private fun iconTextInfo(title: String, content: String): JSONObject {
        return JSONObject()
            .put(
                "animIconInfo",
                JSONObject()
                    .put("type", 0)
                    .put("src", PIC_APP_ICON)
                    .put("loop", true)
                    .put("autoplay", true),
            )
            .put("title", title)
            .put("content", content)
    }

    private fun actionJson(action: Action, background: String?): JSONObject {
        val info = JSONObject()
            .put("type", 2)
            .put("action", action.key)
            .put("actionTitle", action.title)
            .put("actionIntentType", 1)
        if (background != null) info.put("actionBgColor", background)
        return info
    }
}