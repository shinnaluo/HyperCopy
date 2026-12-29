package io.github.hypercopy.sms

import io.github.hypercopy.data.rules.SmsCodeGuards

/**
 * 从一条短信正文里挑出验证码。
 *
 * 关键词定位 + 邻近匹配的思路来自 ShortX 的「验证码提取综合」，具体的候选筛选与打分照
 * XposedSmsCode 的 `SmsCodeUtils` 移植，比早先「谁离关键词近就取谁」稳得多：
 *
 * 1. 紧跟优先——关键词后面只隔了「空格 / 冒号 / 等号 / 为 / 是」的数字，直接认它。
 *    这条比下面的分级更符合人眼读法，也修掉了「验证码 4821，订单号 903412」被 6 位订单号顶掉的错；
 * 2. 中英文分流——中文按「字母数字码」找，英文按「纯数字码」找，英文里找不到再退回字母数字；
 * 3. 前后加边界断言——`123456.231` 这种小数、12 位订单号不会被截出一段当验证码；
 * 4. 去空白重试——`7 9 4 7 0 6` 被空格拆开的短信，先去掉所有空白再匹配一遍；
 * 5. 30 字符邻近窗口——离关键词太远的候选先排除，一个都没有时才退回全部候选，而不是直接判失败；
 * 6. 匹配度分级——6 位纯数字最高，4 位纯数字次之，其他纯数字、字母数字混合、纯字母依次降低，
 *    同级再比距离，距离相同取关键词**后面**那个；日期形状（4 位年份、8 位日期）直接排除。
 *
 * 关键词定位跑两个视图：原文，以及去掉所有空白的原文。HTML 邮件去标签后会留下空格
 * （`验<b>证</b>码` → `验 证 码`），只认原文的话整封邮件会被判成「没有验证码」。
 * 英文关键词一律忽略大小写，`Code` / `CODE` / `code` 不用在表里各写一遍。
 *
 * 用户可以在设置里追加关键词、换掉验证码正则——内置表再全也总有漏的公司写法。
 *
 * 这里是纯函数，不碰 Android API，方便单测。
 */
object SmsCodeExtractor {

    /**
     * 关键词表。
     *
     * 只用来定位，最终取「出现位置最靠前」的那个词——不按表里的顺序，也不按长度。
     * 英文一律忽略大小写，所以 `Code` / `CODE` / `code` 不再各写一条（旧注释说按长度排序
     * 防止短词抢先，那是错的：`scanFirstKeyword` 比的是 index，不是列表下标）。
     *
     * 英文补的是「码」不等于 code 的几种常见写法：`OTP`、`verification number`、`one-time password`。
     * `pin` 故意不加——`pinned`、`spin` 这类词太容易误命中，宁可让用户自己去设置里补。
     */
    private val KEYWORDS: List<String> = listOf(
        "验证代码", "校验代码", "检验代码", "激活代码", "确认代码", "动态代码", "安全代码",
        "登录代码", "登入代码",
        "驗證代碼", "校驗代碼", "檢驗代碼", "確認代碼", "激活代碼", "動態代碼", "登錄代碼", "登入代碼",
        "验证码", "校验码", "检验码", "确认码", "激活码", "动态码", "安全码",
        "登入码", "登录码", "认证码", "识别码", "授权码", "短信口令", "动态密码", "交易码", "上网密码", "随机码", "动态口令",
        "验证密码", "驗證密碼",
        "授权代码",
        "驗證碼", "校驗碼", "檢驗碼", "確認碼", "激活碼", "動態碼",
        "登入碼", "登錄碼", "認證碼", "識別碼", "授權碼", "授權代碼",
        "code", "codes", "passcode", "otp", "verification", "one-time", "one time",
    )

    /**
     * 中文短信用的形状：4-12 位字母数字，前后都不能紧挨着字母数字。
     *
     * 边界断言是关键。没有它，`202312345678` 会被截出前 8 位，`123456.231` 会把小数点前面那段
     * 当验证码——这类误判在账单、物流短信里非常常见。
     *
     * 上限从 8 位放到 12 位是为了 hex / base32 形态的长 token；纯数字的分级候选没有跟着放宽
     * （仍走 [DIGIT_PATTERN] 的 8 位），否则订单号会全被放进来。
     */
    private val ALNUM_PATTERN = Regex(
        """(?<![a-zA-Z0-9])[a-zA-Z0-9]{4,$MAX_ALNUM}(?![a-zA-Z0-9])(?!\.[0-9])""",
    )

    /**
     * 英文短信用的形状：4-8 位纯数字，前后不挨数字，后面还不能接「.数字」。
     *
     * 最后那个 `(?!\.[0-9])` 是小数的补丁：`1234.56` 里的 `1234` 会被它挡掉，
     * 而 `code is 8888.` 这种句号结尾仍然能过。
     */
    private val DIGIT_PATTERN = Regex(
        """(?<![0-9])[0-9]{4,8}(?![0-9])(?!\.[0-9])""",
    )

    /**
     * 「紧跟关键词」用的形状：4-16 位纯数字。
     *
     * 比 [DIGIT_PATTERN] 放宽得多，因为这里的候选必须紧贴着关键词（中间只隔分隔符），
     * 基本不可能是订单号。放宽到 16 位是为了企业 SSO / Cloudflare 那类长 token。
     */
    private val ADJACENT_PATTERN = Regex(
        """(?<![0-9])[0-9]{4,16}(?![0-9])(?!\.[0-9])""",
    )

    /**
     * 关键词和码之间允许出现的「连接词」。
     *
     * 只有这些才算紧挨着：`验证码：123456`、`验证码是123456`、`code is 123456`。
     * 一旦出现「将在」「发送至」这类词，就说明后面那个数字未必是码，交给分级去判。
     */
    private val GAP_WORDS = setOf("", ":", "：", "=", "＝", "-", "–", "—", "为", "是", "is", "are", "was")

    /**
     * 紧跟在候选后面这几个字里出现「已过期」这类字样，说明这串是**作废的旧码**。
     *
     * 通知邮件经常把上一次的码和新码一起写：「您上一次的验证码 309417 已过期，新的验证码为 771234」。
     * 旧码形状完全合法、还比新码更靠近第一个关键词，不挡就会被复制过去——用户填进去永远提示失效。
     *
     * 判据在 [SmsCodeGuards] 里，和验证码规则库共用一份：两边口径一旦不同，
     * 规则库先命中就会把老提取器挡掉的旧码/尾号放出去。
     */
    private fun looksExpired(text: String, from: Int): Boolean = SmsCodeGuards.looksExpired(text, from)

    /**
     * 这个候选是不是「打码手机号的尾号」。
     *
     * 「验证码已发送至 138****8888，请查收」这类通知里，`8888` 的形状完全符合 4 位验证码，
     * 原来会被当成码复制/填入，用户粘进去永远是错的。判据见 [SmsCodeGuards.isMaskedTail]。
     */
    private fun isMaskedTail(text: String, index: Int): Boolean = SmsCodeGuards.isMaskedTail(text, index)

    /**
     * 判断「关键词和码之间」时可以先忽略的纯分隔符。
     *
     * 除了冒号等号这类，还得收一组**闭合括号和引号**：模板写成「`【验证码】4821`」、
     * 「`（验证码）123456`」、「`「验证码」：771234`」时，关键词和码之间隔着一个 `】`。
     * 不剥掉它，「紧跟关键词」这条最准的规则就直接失效，退回打分——
     * 而打分里 6 位的「订单号 903412」稳压 4 位的真码，用户拿到一个能提交但永远不对的数字。
     */
    private val GAP_SEPARATORS = setOf(
        ':', '：', '=', '＝', '-', '–', '—', '.', '·',
        '】', '」', '』', '）', ')', ']', '}', '》', '>',
    )

    private val HAS_CHINESE = Regex("""[\u4e00-\u9fa5]""")

    /** 候选离关键词超过这么多字符就算「不挨着」。 */
    private const val NEAR_WINDOW = 30

    /** 常规字母数字候选的上限；超过的交给 [pickLongToken] 单独判，不带上下文不敢认。 */
    private const val MAX_ALNUM = 12

    /** 长串兜底形状：9–24 位字母数字（含 9–18 位纯数字）。 */
    private val LONG_TOKEN_PATTERN = Regex(
        """(?<![a-zA-Z0-9])[a-zA-Z0-9]{9,24}(?![a-zA-Z0-9])(?!\.[0-9])""",
    )

    /**
     * 被空格拆成小段的码：`12 34 56`、`123 456`。
     *
     * [ADJACENT_PATTERN] 要求第一段就有 4 位，所以这种「两三位一段」的英文模板它够不着，
     * 以前是靠「去掉全部空白再看一遍」凑过去的——英文在那儿会被黏成一整句，
     * 关键词判不了整词（`postcode` 的坑），所以专门补这条形状。
     */
    private val SPLIT_GROUP = Regex("""[0-9]{2,4}(?: +[0-9]{2,4})+""")

    /** 空格拆开的长码最多拼到这么多位，再多基本不是验证码。 */
    private const val MAX_JOINED = 18

    /**
     * 长串附近的「这不是验证码」信号：订单号、快递单、发票、金额、手机号、客服电话。
     *
     * 只用来否掉 [pickLongToken] 的候选——常规形状的 4–8 位数字不受影响，
     * 否则「本次验证码 123456，订单号 903412」这类正文会整条失效。
     * 词表在 [SmsCodeGuards] 里，与验证码规则库共用。
     */
    private fun inStopContext(text: String, index: Int): Boolean =
        SmsCodeGuards.inStopContext(text, index, PROMO_WINDOW)

    private const val LEVEL_DATE = -1
    private const val LEVEL_SKIP = -2
    private const val LEVEL_LETTERS = 0
    private const val LEVEL_ALNUM = 1
    private const val LEVEL_DIGITS = 2
    private const val LEVEL_DIGITS_4 = 3
    private const val LEVEL_DIGITS_6 = 4

    /** 候选周围这么大范围内出现促销词，就不信低等级的候选（纯字母、字母数字）。 */
    private const val PROMO_WINDOW = 40

    /**
     * 促销语境的标志词。
     *
     * 优惠码和验证码长得一样（`SAVE20`、`ABC123`），区别只在上下文：促销邮件一定会出现
     * 「off / % / coupon / 优惠 / 折扣」这类词。命中这些词时跳过纯字母和字母数字候选，
     * 但**纯数字候选照旧**——数字验证码邮件也常带营销尾巴（「新用户立减 20 元」），
     * 一起压掉就变成漏报了。
     *
     * 英文必须按词边界匹配：`off` 做子串会把 `Office`、`offer`、`coffee` 全算成促销，
     * 微软、Notion 这类邮件里的 `AB12CD` 就被白白丢掉了（v1.86 自查查到的一处漏取）。
     */
    private val PROMO_PATTERN = Regex(
        """(?i)(?:\boff\b|%|\bdiscount|\bcoupon|\bpromo|\bvoucher|优惠|折扣|满减|返现|立减|特价|券)""",
    )

    /**
     * 把设置里存的那串文本拆成关键词：逗号、顿号、分号、换行都当分隔符。
     *
     * 顺手去掉空项和纯空白项——用户多敲一个逗号不该让一个空关键词去匹配整篇正文。
     */
    fun parseKeywords(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(',', '，', '、', ';', '；', '\n', '\r')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    /**
     * 设置里的全局自定义正则按串缓存：派发侧每条短信、邮件兜底每封邮件、通知 OCR 每封邮件都
     * 走一次这里，设置值基本不变，以前每次都现场编译一次；上限 256 条，命中即复用。
     * 编译失败的不进缓存，仍 fail-open 返回 null 退回内置那条。
     */
    private val PATTERN_CACHE = object : LinkedHashMap<String, Regex>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Regex>): Boolean = size > 256
    }

    /** 用户自定义的正则解析不出来就返回 null，让调用方退回内置那条，别让整条链路因为手误失效。 */
    fun parsePattern(raw: String?): Regex? {
        if (raw.isNullOrBlank()) return null
        return synchronized(PATTERN_CACHE) {
            PATTERN_CACHE[raw] ?: runCatching { Regex(raw) }.getOrNull()?.also { PATTERN_CACHE[raw] = it }
        }
    }

    /**
     * 链接的三种写法：带协议的、`www.` 开头的、以及短信里最常见的裸域名（`m.tb.cn/h5Gk9QpL`）。
     *
     * 裸域名那种最容易出事：短链路径本来就是「4 到 24 位字母数字」，和验证码同一个形状，
     * 又常常紧跟在「验证码：」后面（`验证码请查收 https://m.tb.cn/h5Gk9QpLzA2`），
     * 于是被当成码写进剪贴板、弹到岛上、再自动填进输入框——用户粘进去永远提示错误。
     */
    private val URL_PATTERNS = listOf(
        Regex("""(?i)\b(?:https?|ftp)://[^\s\u4e00-\u9fa5]+"""),
        Regex("""(?i)\bwww\.[^\s\u4e00-\u9fa5]+"""),
        Regex("""(?i)(?<![\w@.])(?:[a-z0-9](?:[a-z0-9-]*[a-z0-9])?\.)+[a-z]{2,6}(?=[:/?#]|\b)(?:[:/?#][^\s\u4e00-\u9fa5]*)?"""),
    )

    /**
     * 链接里显式写着码的参数：`?code=887766`、`&otp=4821`。
     *
     * 这是唯一「链接里确实有码」的写法——邮件按钮就是靠它把码带过去的。
     * 路径里的随机串（`/h5Gk9QpLzA2`）看着像码，其实与验证码无关。
     */
    private val QUERY_CODE = Regex("""(?i)[?&](?:code|otp|vcode|verification_?code|authcode)=([a-zA-Z0-9]{4,12})""")

    /**
     * 空白与零宽字符。
     *
     * 识别一条文本要压两三次（原文一次、关键词命中一次、候选一次），
     * 以前每次调用都就地 new 一个 Regex，白编译；模式固定，留一个常量即可。
     */
    private val SPACE_RUN = Regex("[\\s\u3000\u200b\u200c\u200d\ufeff]+")

    /**
     * 把链接整段收掉，只留下链接里显式写着的那枚码。
     *
     * 短链路径本身就是「4 到 24 位字母数字」，和验证码同一个形状，又常紧跟关键词
     * （`验证码：请查收，详情 https://m.tb.cn/h5Gk9QpLzA2`），原来会被当成码写进剪贴板、
     * 弹上岛、再自动填进输入框——用户粘进去永远错。所以整段链接先收掉：
     * 有 `?code=` 这类显式参数就换成 ` code 887766 `，让紧邻规则照常认出码；没有就换成一个空格。
     */
    private fun maskUrls(text: String): String {
        var masked = text
        for (pattern in URL_PATTERNS) {
            masked = pattern.replace(masked) { match ->
                val code = QUERY_CODE.find(match.value)?.groupValues?.getOrNull(1)
                if (code != null) " code $code " else " "
            }
        }
        return masked
    }

    /**
     * @param extraKeywords 用户在设置里追加的关键词。
     * @param customPattern 用户自定义的验证码正则，null 或非法时用内置的。
     * @return 命中的验证码；没有任何关键词或没有任何候选时返回 null。
     */
    fun extract(
        text: String,
        extraKeywords: List<String> = emptyList(),
        customPattern: Regex? = null,
        digitsOnly: Boolean = false,
    ): String? {
        if (text.isBlank()) return null
        // 全角数字（`１２３４５６`）先归一成半角：少数国产 App 的邮件模板就是这么写的，
        // 不转的话所有数字正则都认不出来
        val normalized = maskUrls(normalizeWidth(text))
        // 自定义关键词排前面：用户特意加的，命中优先于内置那些通用词
        val keywords = if (extraKeywords.isEmpty()) {
            KEYWORDS
        } else {
            extraKeywords.sortedByDescending { it.length } + KEYWORDS
        }
        // 两个视图：原文，以及去掉全部空白的版本。后者专治 HTML 去标签留下的空格
        // （`验<b>证</b>码` → `验 证 码`），关键词被切散时只有它能认出来
        for (view in listOf(normalized, stripSpaces(normalized)).distinct()) {
            extractIn(view, keywords, customPattern, digitsOnly)?.let { return it }
        }
        return null
    }

    /** 在一个视图里，剩下的只是挑哪个候选。 */
    private fun extractIn(
        text: String,
        keywords: List<String>,
        customPattern: Regex?,
        digitsOnly: Boolean,
    ): String? {
        val keyword = scanFirstKeyword(text, keywords) ?: return null
        if (customPattern != null) {
            // 自定义正则不区分中英文，原文本、去空白各试一次；紧邻规则不掺和——
            // 用户既然自己写了正则，就按他的意思取第一个能匹上的
            pickCustom(text, customPattern, digitsOnly)?.let { return it }
            return pickCustom(stripSpaces(text), customPattern, digitsOnly)
        }
        val compact = stripSpaces(text)
        val chinese = HAS_CHINESE.containsMatchIn(text)
        return if (chinese) {
            // 中文里空格几乎都是排版噪声（包括「7 9 4 7 0 6」这种拆开的码），先去空白找
            pickAdjacent(compact, keywords)
                ?: pick(compact, keyword, ALNUM_PATTERN, digitsOnly)
                ?: pick(text, keyword, ALNUM_PATTERN, digitsOnly)
                ?: pickLongToken(text, keywords, digitsOnly)
        } else {
            // 英文原始文本优先（去空白会把相邻单词黏成一个长串），失败再退。
            // 去空白视图的紧邻检查排在后半段：专治 `code 1234 5678 9012` 这种被空格拆开的长码，
            // 但不能抢在普通 4-8 位判断前面
            pickAdjacent(text, keywords)
                ?: pickSplitAdjacent(text, keywords)
                ?: pick(text, keyword, DIGIT_PATTERN, digitsOnly)
                ?: pick(compact, keyword, DIGIT_PATTERN, digitsOnly)
                ?: pickAdjacent(compact, keywords)
                ?: pick(text, keyword, ALNUM_PATTERN, digitsOnly)
                ?: pickLongToken(text, keywords, digitsOnly)
        }
    }

    /**
     * 紧跟关键词的那个数字，最符合「验证码：123456」的读法。
     *
     * 放在分级之前，是为了修一类会**给错码**的情况：`验证码 4821，订单号 903412`。
     * 纯分级时 6 位订单号稳压 4 位验证码，用户拿到一个能提交但永远不对的数字，
     * 比什么都没取到更糟。
     *
     * 扫的是**全部关键词的全部出现位置**，不是「最早出现的那个关键词」：
     * `Your verification code is: 123456789012` 里最早命中 `verification`，
     * 从它往后量 gap 要跨过 `code is:` 这一整串，长度一超就被判成「不挨着」——
     * 而真正的读法是从最近的 `code` 往后量。多个都能判成紧邻时取 gap 最短的。
     *
     * 日期形状（`验证码将在 20241210 前有效`）在这里也要挡掉，否则紧邻反而更容易误判。
     */
    private fun pickAdjacent(text: String, keywords: List<String>): String? {
        var best: String? = null
        var bestGap = Int.MAX_VALUE
        for (keyword in keywords) {
            for (start in allIndices(text, keyword)) {
                val end = start + keyword.length
                if (end > text.length) continue
                val match = ADJACENT_PATTERN.find(text, end) ?: continue
                if (isMaskedTail(text, match.range.first)) continue
                if (looksExpired(text, match.range.last + 1)) continue
                val gap = text.substring(end, match.range.first)
                if (!isGap(gap)) continue
                if (matchLevel(match.value) < 0) continue
                if (SmsCodeGuards.looksLikeShortHash(match.value)) continue
                if (SmsCodeGuards.looksLikeNonCodeLabel(text, match.range.first)) continue
                if (gap.length >= bestGap) continue
                val joined = joinSplitCode(text, match.value, match.range.last + 1)
                // 9 位以上的长串才看语境：手机号、订单号都长这样，
                // 而 4–8 位的常规码即使旁边写着「客服电话」也照认
                if (joined.length >= 9 && inStopContext(text, match.range.first)) continue
                best = joined
                bestGap = gap.length
            }
        }
        return best
    }

    /**
     * 紧跟关键词、但被空格拆成两三位的码：`Your code is 12 34 56`。
     *
     * 英文模板里这种拆法很常见（人眼更容易读），[ADJACENT_PATTERN] 只管第一段 4 位以上，
     * 所以单独认一次：跳过同样的分隔符之后，连续几段 2–4 位数字、只用空格隔开，拼起来当一枚码。
     */
    private fun pickSplitAdjacent(text: String, keywords: List<String>): String? {
        for (keyword in keywords) {
            for (start in allIndices(text, keyword)) {
                val end = start + keyword.length
                if (end > text.length) continue
                // 段与关键词之间同样只允许分隔符和「is / 为」这类连接词：`code is 12 34 56`
                val match = SPLIT_GROUP.find(text, end) ?: continue
                if (!isGap(text.substring(end, match.range.first))) continue
                if (SmsCodeGuards.looksLikeNonCodeLabel(text, match.range.first)) continue
                val digits = match.value.replace(" ", "")
                if (digits.length !in 4..MAX_JOINED) continue
                if (isDateLike(digits)) continue
                return digits
            }
        }
        return null
    }

    /**
     * 把被空格拆成几段的长码拼回去：`1234 5678 9012` 单看每段都是 4 位，
     * 拼起来才是真正的 12 位码。
     *
     * 只认「空白 + 至少 3 位数字」连着的下一段，最多拼到 18 位。中间一旦冒出别的字符
     * （中文、逗号、句号）就停——`验证码 4821，订单号 903412` 里那个逗号正是分界线。
     */
    private fun joinSplitCode(text: String, first: String, from: Int): String {
        var value = first
        var cursor = from
        while (value.length < MAX_JOINED) {
            var i = cursor
            while (i < text.length && text[i].isWhitespace()) i++
            if (i == cursor) break
            val next = ADJACENT_PATTERN.find(text, i) ?: break
            if (next.range.first != i) break
            if (next.value.length < 3) break
            if (value.length + next.value.length > MAX_JOINED) break
            value += next.value
            cursor = next.range.last + 1
        }
        return value
    }

    /** 关键词与码之间只允许分隔符和「为 / 是 / is」这类连接词。 */
    private fun isGap(raw: String): Boolean {
        if (raw.length > 8) return false
        // 分隔符可以先剥掉：`code is: 1234`、`验证码：为 1234` 都是「关键词 + 分隔符 + 连接词」，
        // 早先要求整段恰好等于一个连接词，这类组合形态就被判成「不挨着」而漏取
        val compact = raw.filterNot { it.isWhitespace() || it in GAP_SEPARATORS }
        return compact.lowercase() in GAP_WORDS
    }

    /** 设置页里那个「测试」用：带上用户当前的关键词和正则跑一遍。 */
    fun test(text: String, rawKeywords: String?, rawPattern: String?): String? {
        return extract(text, parseKeywords(rawKeywords), parsePattern(rawPattern))
    }

    /**
     * 正文里有没有验证码关键词。
     *
     * 用来区分「不是验证码短信」和「是验证码短信但没认出码」——后者才值得记一笔，
     * 也才说明规则或形态需要补。
     */
    fun hasKeyword(text: String, extraKeywords: List<String> = emptyList()): Boolean {
        if (text.isBlank()) return false
        val keywords = if (extraKeywords.isEmpty()) {
            KEYWORDS
        } else {
            extraKeywords + KEYWORDS
        }
        // 和 extract 同一个口径：原文认不出时，去空白版本也要认一次，
        // 否则「验证码被标签切散」会被记成「未识别」，排查时看不出真因
        return scanFirstKeyword(text, keywords) != null ||
            scanFirstKeyword(stripSpaces(text), keywords) != null ||
            scanFirstKeyword(normalizeWidth(text), keywords) != null
    }

    /**
     * 取正文里的公司签名：`【淘宝】`、`[Taobao]` 这类括号内的内容。
     *
     * 通知和记录页显示「淘宝」比显示 1069 开头的号码好认。
     */
    fun parseCompany(text: String): String {
        if (text.isBlank()) return ""
        return COMPANY_PATTERN.findAll(text)
            .map { it.value }
            .filter { it.isNotBlank() }
            .filterNot { looksLikeTemplateTag(it) }
            .joinToString(" ")
            .trim()
    }

    /**
     * 括号里写的是模板标签，不是公司名。
     *
     * `【验证码】4821`、`【校验码】`、`【动态码】` 这类模板把关键词本身也包进了方括号，
     * 签名解析就会把它当成「淘宝」那样的公司名：活动记录来源显示成「验证码」，
     * 通知文案变成「来自 验证码 的验证码已复制」。这类词一律不当签名，退回发送方。
     */
    private val TEMPLATE_TAG_WORDS = listOf(
        "验证码", "校验码", "检验码", "确认码", "激活码", "动态码", "安全码", "认证码",
        "识别码", "授权码", "随机码", "动态密码", "动态口令", "短信口令", "交易码",
        "驗證碼", "校驗碼", "檢驗碼", "確認碼", "激活碼", "動態碼", "認證碼", "授權碼",
    )

    private fun looksLikeTemplateTag(value: String): Boolean {
        val compact = value.filterNot { it.isWhitespace() || it == '　' }
        return TEMPLATE_TAG_WORDS.any { compact.contains(it) }
    }

    private val COMPANY_PATTERN = Regex("""(?<=【)[^】]{1,20}(?=】)|(?<=\[)[^\[\]]{1,20}(?=\])""")

    /** 关键词列表已经拼好，直接扫。英文忽略大小写，中文不受影响。 */
    private fun scanFirstKeyword(text: String, keywords: List<String>): String? {
        var best: String? = null
        var bestIndex = Int.MAX_VALUE
        for (keyword in keywords) {
            // 走 allIndices 而不是裸 indexOf：英文关键词要按整词判，
            // 否则 `postcode` 里的 `code` 也会被当成定位点
            val index = allIndices(text, keyword).firstOrNull() ?: continue
            if (index < bestIndex) {
                bestIndex = index
                best = keyword
            }
        }
        return best
    }

    /**
     * 走用户自定义正则时挑码：第一个能匹上、又不是日期的就算。
     *
     * 原来这一段是直接复用 [pick] 的，等于把内置那套「猜哪个像码」的判据全套在用户的正则上，
     * 三处都会出错：
     * 1. [pick] 拿的是整段匹配，用户写成 `验证码(\d{6})` 时取到的是「验证码123456」，
     *    写进剪贴板、填进输入框，粘过去永远提示错误；
     * 2. 形状分级要求纯字母码必须全大写（那是为了不把英文单词当码），用户写明 `[a-z]{6}` 也被丢掉；
     * 3. 促销语境、短哈希、打码尾号这些判据同样是「猜」，用户已经明说了取什么，不该再猜。
     *
     * 只留一条全局判据：日期形状（`20241210`）不是验证码——用户在设置里手抖写成 `\d{8}`
     * 时，第一个能匹上的往往正是「有效期至 20241210」，那种码给出去还不如不给。
     * 有捕获组就取第一组，空匹配跳过继续往下找。
     */
    private fun pickCustom(text: String, pattern: Regex, digitsOnly: Boolean): String? {
        for (match in pattern.findAll(text)) {
            val value = if (match.groupValues.size > 1) match.groupValues[1] else match.value
            if (value.isBlank()) continue
            if (digitsOnly && !value.all { it.isDigit() }) continue
            if (isDateLike(value)) continue
            return value
        }
        return null
    }

    /** 在给定文本里挑一个候选：先按邻近窗口过滤，再按匹配度、距离、前后顺序排名。 */
    private fun pick(text: String, keyword: String, pattern: Regex, digitsOnly: Boolean = false): String? {
        val keywordIndices = allIndices(text, keyword)
        if (keywordIndices.isEmpty()) return null
        val candidates = pattern.findAll(text)
            .map { it.value to it.range.first }
            .filter { it.first.isNotEmpty() }
            // 打码手机号的尾号不是验证码，先剔掉，免得它靠「4 位紧邻关键词」赢过别的候选
            .filterNot { isMaskedTail(text, it.second) }
            .toList()
        if (candidates.isEmpty()) return null

        // 关键词可能出现多次（签名里有、正文里又有），按最近的那次算距离
        fun minDistance(index: Int): Int = keywordIndices.minOf { distance(it, index) }
        fun isAfter(index: Int): Boolean = keywordIndices.any { index >= it }

        val near = candidates.filter { minDistance(it.second) <= NEAR_WINDOW }
        val pool = if (near.isEmpty()) candidates else near

        var best: String? = null
        var bestLevel = Int.MIN_VALUE
        var bestDistance = Int.MAX_VALUE
        var bestAfter = false
        for ((code, index) in pool) {
            if (digitsOnly && !code.all { it.isDigit() }) continue
            // 提交号不是验证码：GitHub 的 CI 邮件里全是 7 位短哈希
            if (SmsCodeGuards.looksLikeShortHash(code)) continue
            // 前面紧贴着「订单号 / 会员号 / 积分 / 尾号」这类标签的不是验证码：
            // 4–8 位的会员号、订单号形状和验证码一模一样，不挡就会被复制出去
            if (SmsCodeGuards.looksLikeNonCodeLabel(text, index)) continue
            // 作废的旧码不当候选：邮件里「上一次的验证码 xxx 已过期」和新码常一起出现
            if (looksExpired(text, index + code.length)) continue
            // 9 位以上的串落在订单/电话/金额语境里就当它不是验证码：
            // 手机号（11 位）也满足「4–12 位字母数字」，不挡就会把客服电话写进剪贴板
            if (code.length >= 9 && inStopContext(text, index)) continue
            val level = matchLevel(code)
            // 日期形状只用来排除，不参与兜底：以前整条短信只有日期时
            // （「验证码将在 20241210 前有效」），会把日期原样当验证码返回
            if (level < LEVEL_LETTERS) continue
            // 促销语境里的字母数字串多半是优惠码，宁可不给
            if (level <= LEVEL_ALNUM && inPromoContext(text, index)) continue
            val dist = minDistance(index)
            val after = isAfter(index)
            val better = level > bestLevel ||
                (level == bestLevel && dist < bestDistance) ||
                (level == bestLevel && dist == bestDistance && after && !bestAfter)
            if (better) {
                best = code
                bestLevel = level
                bestDistance = dist
                bestAfter = after
            }
        }
        return best
    }

    /**
     * 最后一道兜底：常规形状都取不到时，认一个「贴着关键词的长串」。
     *
     * 常规候选故意卡在「数字 8 位 / 字母数字 12 位」，因为再放宽就会把订单号、手机号全收进来。
     * 可确实存在 13–24 位的 token（部分 SSO、Cloudflare、自建系统）。折中办法是：
     * 只在词窗内、且**没落在订单/电话/金额语境里**时才认它——错码比取不到更糟。
     */
    private fun pickLongToken(text: String, keywords: List<String>, digitsOnly: Boolean): String? {
        val keywordIndices = keywords.flatMap { allIndices(text, it) }
        if (keywordIndices.isEmpty()) return null
        var best: String? = null
        var bestDistance = Int.MAX_VALUE
        LONG_TOKEN_PATTERN.findAll(text).forEach { match ->
            val code = match.value
            if (code.length <= MAX_ALNUM) return@forEach
            // 必须带数字：没有数字的长串多半是英文单词（`authentication`），不是码
            if (code.none { it.isDigit() }) return@forEach
            if (digitsOnly && !code.all { it.isDigit() }) return@forEach
            if (isDateLike(code)) return@forEach
            val index = match.range.first
            val dist = keywordIndices.minOf { distance(it, index) }
            if (dist > NEAR_WINDOW) return@forEach
            if (inStopContext(text, index)) return@forEach
            // 长串同样要过促销判断：去空白视图里 `UsecodeSAVE20for20` 会被拼成一个长串
            if (inPromoContext(text, index)) return@forEach
            if (dist < bestDistance) {
                best = code
                bestDistance = dist
            }
        }
        return best
    }

    /** 长串附近出现这些词，说明它更可能是订单号 / 手机号 / 金额，不是验证码。 */
    private fun allIndices(text: String, keyword: String): List<Int> {
        if (keyword.isEmpty()) return emptyList()
        val indices = mutableListOf<Int>()
        val needsWord = hasAsciiLetters(keyword)
        // 必须忽略大小写，否则原文写的是 `CODE`、这里拿小写 `code` 去找会找不到，定位就白做了
        var index = text.indexOf(keyword, 0, ignoreCase = true)
        while (index >= 0) {
            if (!needsWord || isWholeWord(text, index, index + keyword.length)) indices.add(index)
            index = text.indexOf(keyword, index + keyword.length, ignoreCase = true)
        }
        return indices
    }

    /** 关键词里带英文字母就要按整词判，中文关键词（`验证码`）不需要这层。 */
    private fun hasAsciiLetters(keyword: String): Boolean =
        keyword.any { it in 'a'..'z' || it in 'A'..'Z' }

    /**
     * 英文关键词必须是整词。
     *
     * `code` 做子串匹配会吃进 `postcode`、`barcode`、`zipcode`、`encode`：
     * 「Your parcel was delivered to postcode 200433」就是一条普通物流通知，
     * 邮编却因为「紧跟在 code 后面」被当成验证码写进剪贴板、弹上岛、再自动填进输入框。
     * 左右两边都不能紧挨着字母，才算这个词真的出现了。
     */
    private fun isWholeWord(text: String, start: Int, end: Int): Boolean {
        if (start > 0 && text[start - 1].isAsciiLetter()) return false
        if (end < text.length && text[end].isAsciiLetter()) return false
        return true
    }

    private fun Char.isAsciiLetter(): Boolean = this in 'a'..'z' || this in 'A'..'Z'

    private fun distance(a: Int, b: Int): Int = if (a >= b) a - b else b - a

    /** 候选附近有没有促销词。有就说明这更像优惠码活动，不是登录验证码。 */
    private fun inPromoContext(text: String, index: Int): Boolean {
        val start = (index - PROMO_WINDOW).coerceAtLeast(0)
        val end = (index + PROMO_WINDOW).coerceAtMost(text.length)
        return PROMO_PATTERN.containsMatchIn(text.substring(start, end))
    }

    private fun matchLevel(code: String): Int {
        if (code.all { it.isDigit() }) {
            // 年月日形状的数字多半是日期，排在所有验证码后面，宁可不选也别选错
            if (isDateLike(code)) return LEVEL_DATE
            return when (code.length) {
                6 -> LEVEL_DIGITS_6
                4 -> LEVEL_DIGITS_4
                else -> LEVEL_DIGITS
            }
        }
        /**
         * 纯字母只有在**全大写**时才算候选。
         *
         * 纯字母码真实存在（`ABCDEF`），但英文邮件里的普通单词也是纯字母：
         * `Your verification code has expired` 曾经会把 `Your` 当成验证码返回。
         * 全大写这条要求刚好把两者分开，代价是小写形态的字母码会漏——那种极罕见。
         */
        if (code.all { it.isLetter() }) {
            return if (code.all { it.isUpperCase() }) LEVEL_LETTERS else LEVEL_SKIP
        }
        return LEVEL_ALNUM
    }

    /** `2024` 这种年份、`20231210` 这种日期；其余数字一律当验证码候选。 */
    private fun isDateLike(code: String): Boolean {
        if (code.length == 4) {
            val year = code.toIntOrNull() ?: return false
            return year in 1900..2099
        }
        if (code.length == 8) {
            val year = code.substring(0, 4).toIntOrNull() ?: return false
            val month = code.substring(4, 6).toIntOrNull() ?: return false
            val day = code.substring(6, 8).toIntOrNull() ?: return false
            return year in 1900..2099 && month in 1..12 && day in 1..31
        }
        return false
    }

    /**
     * 去掉所有空白，顺便去掉零宽字符。
     *
     * 零宽字符（`&#8203;` 解码出来的那些）视觉上什么都不显示，却能把一串数字切成两段，
     * 正则里的「连续数字」直接断掉。HTML 邮件防爬会插这东西。
     */
    internal fun stripSpaces(text: String): String = text.replace(SPACE_RUN, "")

    /**
     * 全角数字与字母归一成半角。
     *
     * 只动 `０-９`、`Ａ-Ｚ`、`ａ-ｚ` 这三段：全角标点（`：`、`，`）留着，用户在
     * 习惯上就用它们，改了反而影响关键词与 gap 的判断。
     */
    private fun normalizeWidth(text: String): String {
        var changed = false
        val chars = CharArray(text.length)
        for (i in text.indices) {
            val c = text[i]
            chars[i] = when {
                c in '\uFF10'..'\uFF19' -> ((c - '\uFF10') + '0'.code).toChar().also { changed = true }
                c in '\uFF21'..'\uFF3A' -> ((c - '\uFF21') + 'A'.code).toChar().also { changed = true }
                c in '\uFF41'..'\uFF5A' -> ((c - '\uFF41') + 'a'.code).toChar().also { changed = true }
                else -> c
            }
        }
        return if (changed) String(chars) else text
    }
}