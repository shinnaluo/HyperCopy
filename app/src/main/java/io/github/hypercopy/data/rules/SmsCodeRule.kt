package io.github.hypercopy.data.rules

/**
 * 一条验证码规则。
 *
 * 以前只有「一张内置关键词表 + 一个可选正则」，用户想适配某个自家公司/银行的口径，
 * 只能改一个全局正则，改完把别的写法全带偏。规则库把这件事拆成一条条独立的规则：
 * 各自有关键字、码的形状、长度区间，按优先级依次匹配，命中哪条就在记录里写哪条。
 *
 * 字段取自信驿 Relay 的规则包（机构名 / 关键字 / 类型 / 长度 / 正则 / 优先级 / 示例），
 * 只保留 HyperCopy 真用得上的部分——没有「地区包」「远程刷新」这些层级。
 */
data class SmsCodeRule(
    val id: String,
    /** 机构名，记录里回显的就是它；为空时退回规则自身的用途说明。 */
    val name: String,
    /** 定位词：正文里出现任意一个才算这条规则的候选。为空表示不靠关键词，直接全篇找。 */
    val keywords: List<String>,
    /** 码的形状。同一条规则可以同时接受多种形状。 */
    val shapes: Set<CodeShape>,
    val minLength: Int,
    val maxLength: Int,
    /** 可选的自定义正则。给了就只用它取码，不再走关键字 + 形状那条路。 */
    val regex: String? = null,
    /** 越大越先匹配。内置通用规则压在最低档，专项规则压在上面。 */
    val priority: Int,
    /** 内置规则只读；用户自己的规则可以改可以删。 */
    val builtin: Boolean = true,
    /** 用户在列表里关掉这条规则后为 false。 */
    val enabled: Boolean = true,
    /** 列表里给人看的示例，也拿去当「测一测」的默认样本。 */
    val example: String = "",
)

/** 验证码的形状。和 [io.github.hypercopy.sms.SmsCodeExtractor] 的三档候选一一对应。 */
enum class CodeShape {
    /** 纯数字：绝大多数短信验证码。 */
    Digits,

    /** 纯字母：少数海外服务。 */
    Letters,

    /** 字母数字混合：企业 SSO、Cloudflare 这类。 */
    Alnum,
}

/** 命中的结果：码本身 + 是哪条规则认出来的。 */
data class SmsCodeMatch(val code: String, val rule: SmsCodeRule)

/**
 * 内置规则集。
 *
 * 顺序不代表优先级（真正排序在 [SmsCodeRuleEngine] 里按 priority），这里只按「越专项越靠前」摆，
 * 方便在列表页看。通用规则压在最底下，专门用来兜住没被任何专项规则覆盖的短信。
 */
object BuiltinSmsCodeRules {

    private val GENERAL_CN_KEYWORDS = listOf(
        "验证码", "校验码", "检验码", "确认码", "激活码", "动态码", "安全码", "认证码",
        "识别码", "授权码", "随机码", "动态密码", "动态口令", "短信口令", "交易码",
        "驗證碼", "校驗碼", "檢驗碼", "確認碼", "激活碼", "動態碼", "認證碼", "授權碼",
        "验证代码", "校验代码", "确认代码", "授权代码", "动态代码", "安全代码",
        "验证密码",
    )

    private val GENERAL_EN_KEYWORDS = listOf(
        "code", "codes", "passcode", "otp", "verification", "one-time", "one time",
    )

    val rules: List<SmsCodeRule> = listOf(
        SmsCodeRule(
            id = "sms.bank",
            name = "银行",
            keywords = listOf(
                "招商银行", "工商银行", "建设银行", "农业银行", "中国银行", "交通银行", "邮储银行",
                "浦发银行", "中信银行", "民生银行", "兴业银行", "光大银行", "华夏银行", "平安银行",
                "广发银行", "北京银行", "上海银行", "宁波银行", "台州银行", "农村商业银行", "农商行",
                "微众银行", "网商银行", "浙商银行", "渤海银行", "恒丰银行", "村镇银行",
                "汇丰", "渣打", "花旗", "东亚银行", "中银香港", "招商永隆",
                "信用卡", "储蓄卡", "银行卡", "网银", "手机银行",
            ),
            shapes = setOf(CodeShape.Digits),
            minLength = 6,
            maxLength = 6,
            priority = 70,
            example = "【招商银行】您正在进行手机银行登录，验证码 831904，5分钟内有效。",
        ),
        SmsCodeRule(
            id = "sms.wallet",
            name = "支付与钱包",
            keywords = listOf("支付宝", "微信支付", "云闪付", "银联", "财付通", "数字人民币"),
            shapes = setOf(CodeShape.Digits),
            minLength = 6,
            maxLength = 6,
            priority = 65,
            example = "【支付宝】验证码 391827，您正在登录支付宝，请勿泄露给他人。",
        ),
        SmsCodeRule(
            id = "sms.securities",
            name = "证券基金保险",
            keywords = listOf(
                "证券", "券商", "基金", "保险", "期货", "华泰", "国泰君安", "招商证券",
                "广发证券", "平安证券", "东方财富", "同花顺", "天天基金",
            ),
            shapes = setOf(CodeShape.Digits),
            minLength = 6,
            maxLength = 6,
            priority = 58,
            example = "【华泰证券】您正在登录涨乐财富通，验证码 612038，请勿泄露。",
        ),
        SmsCodeRule(
            id = "sms.travel",
            name = "出行与航旅",
            keywords = listOf(
                "12306", "铁路", "高铁", "火车票", "机票", "航班", "航旅", "携程", "飞猪",
                "去哪儿", "同程", "滴滴",
            ),
            shapes = setOf(CodeShape.Digits),
            minLength = 4,
            maxLength = 8,
            priority = 52,
            example = "【铁路12306】您的验证码为 726451，请勿告知他人。",
        ),
        SmsCodeRule(
            id = "sms.office",
            name = "企业办公",
            keywords = listOf(
                "钉钉", "企业微信", "飞书", "Lark", "腾讯会议", "腾讯文档", "WPS", "石墨",
                "Notion", "Slack", "Zoom", "Teams",
            ),
            shapes = setOf(CodeShape.Digits, CodeShape.Alnum),
            minLength = 4,
            maxLength = 8,
            priority = 48,
            example = "【钉钉】验证码 583920，用于登录钉钉账号。",
        ),
        SmsCodeRule(
            id = "sms.game",
            name = "游戏",
            keywords = listOf(
                "米哈游", "米游社", "崩坏", "原神", "星穹铁道", "库街区", "腾讯游戏",
                "网易游戏", "Epic", "PlayStation", "Xbox", "Nintendo",
            ),
            shapes = setOf(CodeShape.Digits),
            minLength = 4,
            maxLength = 8,
            priority = 45,
            example = "【米哈游】您的验证码为 481902，5 分钟内有效。",
        ),
        SmsCodeRule(
            id = "sms.education",
            name = "教育",
            keywords = listOf(
                "学信网", "超星", "学习通", "雨课堂", "智慧树", "中国大学MOOC", "教务系统",
            ),
            shapes = setOf(CodeShape.Digits),
            minLength = 4,
            maxLength = 8,
            priority = 45,
            example = "【学信网】您的验证码是 630517，请勿泄露。",
        ),
        SmsCodeRule(
            id = "sms.overseas",
            name = "海外服务",
            keywords = listOf(
                "PayPal", "Amazon", "Netflix", "Meta", "Instagram", "WhatsApp", "Discord",
                "Twitter", "Binance", "Coinbase", "TikTok", "Uber", "Airbnb", "Spotify",
            ),
            shapes = setOf(CodeShape.Digits, CodeShape.Alnum),
            minLength = 4,
            maxLength = 8,
            priority = 40,
            example = "Your PayPal verification code is 731284.",
        ),
        SmsCodeRule(
            id = "sms.carrier",
            name = "运营商",
            keywords = listOf(
                "中国移动", "中国联通", "中国电信", "移动营业厅", "联通营业厅", "电信营业厅",
                "10086", "10010", "10000", "积分兑换", "话费", "验证密码", "宽带",
            ),
            shapes = setOf(CodeShape.Digits),
            minLength = 6,
            maxLength = 6,
            priority = 60,
            example = "【中国移动】您的登录验证码为 604218，请于 5 分钟内输入。",
        ),
        SmsCodeRule(
            id = "sms.ecommerce",
            name = "电商与外卖",
            keywords = listOf("淘宝", "天猫", "京东", "拼多多", "抖音", "快手", "美团", "饿了么", "盒马", "闲鱼"),
            shapes = setOf(CodeShape.Digits),
            minLength = 6,
            maxLength = 6,
            priority = 60,
            example = "【淘宝】验证码 582014，您正在登录淘宝账号。",
        ),
        SmsCodeRule(
            id = "sms.developer",
            name = "开发者平台",
            keywords = listOf(
                "GitHub", "Google", "Microsoft", "Apple", "Azure", "AWS", "Cloudflare",
                "腾讯云", "阿里云", "华为云", "OpenAI", "Steam",
            ),
            shapes = setOf(CodeShape.Digits, CodeShape.Alnum),
            minLength = 6,
            maxLength = 8,
            priority = 55,
            example = "Your GitHub verification code is 493817.",
        ),
        SmsCodeRule(
            id = "sms.government",
            name = "政务与社保",
            keywords = listOf("政务服务", "社保", "医保", "公积金", "个人所得税", "电子税务局", "交管12123"),
            shapes = setOf(CodeShape.Digits),
            minLength = 6,
            maxLength = 6,
            priority = 55,
            example = "【浙江政务服务】您的验证码是 726451，10分钟内有效。",
        ),
        SmsCodeRule(
            id = "sms.general.en",
            name = "通用（英文）",
            keywords = GENERAL_EN_KEYWORDS,
            shapes = setOf(CodeShape.Digits),
            minLength = 4,
            maxLength = 8,
            priority = 20,
            example = "Use code 731 284 to sign in. It expires in 10 minutes.",
        ),
        SmsCodeRule(
            id = "sms.general.cn",
            name = "通用（中文）",
            keywords = GENERAL_CN_KEYWORDS,
            shapes = setOf(CodeShape.Digits, CodeShape.Alnum),
            minLength = 4,
            maxLength = 8,
            priority = 10,
            example = "您的验证码是 4821，请勿告诉他人。",
        ),
    )

    fun byId(id: String): SmsCodeRule? = rules.firstOrNull { it.id == id }
}
