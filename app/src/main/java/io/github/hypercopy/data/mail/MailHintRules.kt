package io.github.hypercopy.data.mail

import org.json.JSONArray
import org.json.JSONObject

/**
 * 邮箱「这封要不要管」的三组词。
 *
 * 以前这三组词写死在 `MailIntent` 里：强意图（主题里直接写着验证码）、弱意图（登录 / 安全这类
 * 间接说法）、负向词（营销 / 账单 / 物流，用来否决弱意图）。写死的代价是每加一个说法就得发一版，
 * 而邮件的标题措辞几乎每周都在变——银行换成「身份确认」、国外服务写成 "security alert"，
 * 用户只能等下一个版本。
 *
 * 现在词表挪到数据层，由 [MailHintStore] 持久化、由云端包覆盖：代码里这份只是「第一次装、
 * 或者拉不到云端时」的打底，保证离线也认得出最基本的验证码邮件。
 *
 * @param source 这份词从哪来：[SOURCE_BUILTIN] 内置打底，[SOURCE_CLOUD] 云端下发
 * @param version 云端包的版本号；内置那份是 0
 */
data class MailHintRules(
    val strong: List<String> = emptyList(),
    val weak: List<String> = emptyList(),
    val negative: List<String> = emptyList(),
    val source: String = SOURCE_BUILTIN,
    val version: Int = 0,
) {
    val isEmpty: Boolean get() = strong.isEmpty() && weak.isEmpty() && negative.isEmpty()

    fun withStrong(words: List<String>): MailHintRules = copy(strong = normalize(words))

    fun withWeak(words: List<String>): MailHintRules = copy(weak = normalize(words))

    fun withNegative(words: List<String>): MailHintRules = copy(negative = normalize(words))

    /** 按用户改过的词表重算来源：动过一个词就不再是「原样的内置」了。 */
    fun asEdited(): MailHintRules = copy(source = SOURCE_EDITED)

    fun toJson(): JSONObject = JSONObject()
        .put("source", source)
        .put("version", version)
        .put("strong", JSONArray(strong))
        .put("weak", JSONArray(weak))
        .put("negative", JSONArray(negative))

    companion object {
        const val SOURCE_BUILTIN = "builtin"
        const val SOURCE_CLOUD = "cloud"
        const val SOURCE_EDITED = "edited"

        /** 去重、去空白、去大小写重复：匹配时统一 lowercase，词表里混着大写等于白存。 */
        fun normalize(words: List<String>): List<String> = words
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()

        fun fromJson(root: JSONObject): MailHintRules = MailHintRules(
            strong = normalize(root.optJSONArray("strong").toStringList()),
            weak = normalize(root.optJSONArray("weak").toStringList()),
            negative = normalize(root.optJSONArray("negative").toStringList()),
            source = root.optString("source", SOURCE_CLOUD).ifBlank { SOURCE_CLOUD },
            version = root.optInt("version", 0),
        )

        private fun JSONArray?.toStringList(): List<String> {
            if (this == null) return emptyList()
            return buildList {
                for (index in 0 until length()) {
                    optString(index).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }

        /**
         * 内置打底词表。
         *
         * 强词含繁体写法（QQ 邮箱的繁体模板）和常见英文邮件客户端的措辞；弱词比强词松一档，
         * 只用来回答「要不要立刻去收一次信」；负向词只否决弱词，不动强词。
         */
        val Default = MailHintRules(
            strong = normalize(
                listOf(
                    "验证码", "驗證碼", "校验码", "校驗碼", "检证码", "驗証碼",
                    "验证代码", "校验代码", "登录代码", "登入代码", "驗證代碼", "登錄代碼", "登入代碼",
                    "动态码", "動態碼", "动态密码", "動態密碼",
                    "安全码", "安全碼", "确认码", "確認碼", "激活码", "激活碼",
                    "登录码", "登入碼", "认证码", "認證碼", "校验代码", "驗證代碼",
                    "口令", "一次性密码", "一次性密碼", "验证密码", "驗證密碼",
                    "verification code", "verify code", "security code", "passcode",
                    "one-time", "one time code", "otp", "2fa", "two-factor",
                    "verification", "verify your", "sign-in code", "login code",
                    "single-use code", "confirmation code", "access code",
                ),
            ),
            weak = normalize(
                listOf(
                    "验证", "驗證", "校验", "校驗", "登录", "登入", "帳号", "帐号", "账号", "账户", "帐户", "賬戶",
                    "安全提醒", "安全通知", "异常登录", "異常用戶", "身份", "激活", "激活碼",
                    "绑定", "綁定", "重置", "找回", "确认", "確認", "解锁", "解鎖",
                    "code", "verif", "sign in", "sign-in", "signin", "log in", "login", "logon",
                    "security", "secure", "passcode", "password", "otp", "auth", "alert", "one-time",
                ),
            ),
            negative = normalize(
                listOf(
                    "促销", "促銷", "优惠", "優惠", "折扣", "领券", "領券", "红包", "紅包", "满减", "滿減",
                    "大促", "秒杀", "秒殺", "包邮", "包郵", "新品", "上新", "特价", "特價", "限时", "限時",
                    "活动", "活動", "中奖", "中獎", "抽奖", "抽獎", "积分", "積分", "会员日", "會員日",
                    "退订", "退訂", "订阅", "訂閱", "电子报", "電子報", "营销", "營銷", "广告", "廣告",
                    "账单", "帳單", "对账", "對賬", "发票", "發票", "工资", "工資", "物流", "发货", "發貨",
                    // 单个 "sale" 不能进表：Salesforce 这类发码邮件里全是 "sales"，
                    // 原来的写法靠前后空格规避，而词表统一 trim 会把这个保护抹掉
                    "on sale", "clearance",
                    "unsubscribe", "newsletter", "promotion", "promo", "discount",
                    "coupon", "offer", "deals", "invoice", "receipt", "statement", "shipped", "shipping",
                ),
            ),
        )
    }
}
