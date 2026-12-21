package io.github.hypercopy.island

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.graphics.drawable.Icon
import android.os.Bundle
import io.github.hypercopy.HyperLog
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
    private const val TAG = "HyperCopyIsland"

    /** 系统对整段 `miui.focus.param` 有长度上限，超了直接丢岛（通知照发）。 */
    private const val PARAM_BYTE_LIMIT = 3072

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

    /**
     * 图标已经在手（比如目标 App 的图标）时走这个。
     *
     * 岛上有两个跳转按钮时，用户分不清哪个去哪个 App，就是靠图标认的；
     * 三个按钮全用同一枚系统占位图，等于把这条线索丢了。
     */
    fun action(icon: Icon, title: String, pendingIntent: PendingIntent): Notification.Action {
        return Notification.Action.Builder(icon, title, pendingIntent).build()
    }

    /** 把动作、图片和参数挂到通知上，两个岛共用这一段。 */
    fun attach(notification: Notification, actions: Bundle, pics: Bundle, param: String) {
        val extras = Bundle()
        // 收成小岛时没有动作，空 Bundle 不挂：系统把「有 actions 字段」当作可操作提示
        if (!actions.isEmpty) extras.putBundle(KEY_ACTIONS, actions)
        extras.putBundle(KEY_PICS, pics)
        notification.extras.putAll(extras)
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
        withBigIsland: Boolean = true,
    ): String {
        val param = compose(
            ticker = ticker,
            bigTitle = bigTitle,
            bigFrontTitle = bigFrontTitle,
            bigContent = bigContent,
            rightPic = rightPic,
            iconTextTitle = iconTextTitle,
            iconTextContent = iconTextContent,
            baseTitle = baseTitle,
            baseContent = baseContent,
            shareTitle = shareTitle,
            actions = actions,
            asTextButtons = asTextButtons,
            tight = false,
            withBigIsland = withBigIsland,
        )
        if (param.toByteArray(Charsets.UTF_8).size <= PARAM_BYTE_LIMIT) return param
        // 正常字数下走不到这里。真超了就把三处正文压到 12 个码点重来：系统对超限的
        // `miui.focus.param` 是整段丢弃，通知还在、岛没了，看起来像模块坏了。
        HyperLog.w(TAG, "island param over ${PARAM_BYTE_LIMIT}B, shrinking content")
        return compose(
            ticker = ticker,
            bigTitle = bigTitle,
            bigFrontTitle = bigFrontTitle,
            bigContent = bigContent,
            rightPic = rightPic,
            iconTextTitle = iconTextTitle,
            iconTextContent = iconTextContent,
            baseTitle = baseTitle,
            baseContent = baseContent,
            shareTitle = shareTitle,
            actions = actions,
            asTextButtons = asTextButtons,
            tight = true,
            withBigIsland = withBigIsland,
        )
    }

    /** 文字先过 [IslandText]：岛只按字面排版，换行和方向控制符都会把版面搞乱。 */
    private fun compose(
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
        asTextButtons: Boolean,
        tight: Boolean,
        withBigIsland: Boolean,
    ): String {
        val tick = IslandText.title(ticker)
        val title = IslandText.title(bigTitle)
        val front = IslandText.title(bigFrontTitle)
        val body = if (tight) IslandText.tight(bigContent) else IslandText.content(bigContent)
        val iconTitle = IslandText.title(iconTextTitle)
        val iconBody = if (tight) IslandText.tight(iconTextContent) else IslandText.content(iconTextContent)
        val baseT = IslandText.title(baseTitle)
        val baseC = if (tight) IslandText.tight(baseContent) else IslandText.content(baseContent)
        val share = IslandText.title(shareTitle)
        val actionArray = JSONArray().apply {
            actions.take(if (asTextButtons) 2 else 1).forEach { action ->
                put(actionJson(action.copy(title = IslandText.title(action.title)), action.background.takeUnless { asTextButtons }))
            }
        }
        // 只带小岛形态时必须把 bigIslandArea 整段省掉：系统每收到一次带大岛区域的更新，
        // 就会把岛重新摊成大岛一次（收成小岛那一刻会再摊一次，而且这次没有按钮——
        // 用户看到的就是「大岛 → 小岛 → 又一个没有按钮的大岛」）。
        val islandParams = JSONObject()
            .put("islandProperty", 1)
            .put("islandPriority", 2)
            .put("islandOrder", false)
            .put("dismissIsland", false)
            .put("maxSize", false)
            .put("needCloseAnimation", withBigIsland)
            .put("smallIslandArea", smallIslandArea())
            .put("shareData", JSONObject().put("title", share))
        if (withBigIsland) {
            islandParams.put("bigIslandArea", bigIslandArea(title, front, body, rightPic))
        }
        val actionParams = JSONObject()
            .put("protocol", 3)
            .put("business", "code")
            .put("updatable", true)
            .put("ticker", tick)
            // 息屏那行字；不给就用应用名，别让系统拿整段正文去凑
            .put("aodTitle", baseT.ifBlank { tick })
            .put("enableFloat", true)
            .put("isShowNotification", true)
            // 首次浮起时不摊开：只有真有大岛内容时才值得摊
            .put("islandFirstFloat", withBigIsland)
            .put("tickerPic", PIC_APP_ICON)
            .put("param_island", islandParams)
            .put("iconTextInfo", iconTextInfo(iconTitle, iconBody))
            .put("baseInfo", JSONObject().put("title", baseT).put("content", baseC).put("type", 2))
        if (asTextButtons) {
            actionParams.put("textButton", actionArray)
        } else if (actionArray.length() > 0) {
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