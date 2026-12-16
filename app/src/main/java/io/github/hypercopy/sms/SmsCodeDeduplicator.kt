package io.github.hypercopy.sms

/**
 * 双通道判重。
 *
 * 同一条短信会从两条路进来：系统广播（`SmsCodeReceiver`）和 system_server 转发
 * （`SmsCodeBridgeReceiver`），两者跑在不同线程上。早先的写法是「先判断、再赋值」两步，
 * 两个线程同时进来时都能通过判断，于是同一条验证码被键入两遍，输入框里出现 `123456123456`。
 * 这里把判断和记账放进同一把锁，同一时刻只允许一个线程通过。
 *
 * 判重条件照 XposedSmsCode：同号码同验证码，或正文完全一致，30 秒内算重复。
 * 只看验证码不够——同一家连发两次的第二次往往是用户重新点了「获取验证码」，得让过去。
 */
object SmsCodeDeduplicator {

    private const val WINDOW_MILLIS = 30_000L

    /**
     * 跨通道判重窗口。
     *
     * 很多站点登录时短信和邮件各发一条，码是同一个。两条都处理的结果是：剪贴板被同一个码写两遍，
     * 通知叠两条。所以同一个码在 [CROSS_CHANNEL_WINDOW_MILLIS] 内只要已经从另一条通道来过，
     * 后来的这条就丢掉。短信和短信之间仍按各自的规则办——同一家连发两次给同一个码，
     * 那是用户重按了「获取验证码」，得让过去。
     */
    private const val CROSS_CHANNEL_WINDOW_MILLIS = 60_000L

    /** 「命中了关键词却没认出码」这种记录按发送方限流：同一家号码 10 分钟只记一条。 */
    private const val MISS_WINDOW_MILLIS = 10 * 60_000L

    /**
     * 邮件通道自己的重复窗口。
     *
     * 同一封验证码邮件会走两条路：邮件 App 弹通知时通知监听抓一次，IMAP 轮询过一会儿
     * 又从头翻到同一封（轮询只认 UID 游标，够不到通知监听那一侧）。上面那 30 秒的窗口
     * 挡不住 15 分钟后的第二次派发，结果是同一个码被写两遍剪贴板、弹两次通知。
     *
     * 按「同一个码」判定，窗口给足 15 分钟——验证码本身的有效期就是十分钟上下，
     * 过了这个点同一个码再来一次也已经没用了。代价写在这里：同一站点 15 分钟内
     * 重发了一模一样的码，第二次会被吞掉。短信不走这条规则，重按「获取验证码」照旧放行。
     */
    private const val MAIL_REPEAT_WINDOW_MILLIS = 15 * 60_000L

    private const val MISS_MAX_SENDERS = 32

    private var lastCode = ""
    private var lastSender = ""
    private var lastBody = ""
    private var lastAt = 0L

    /** 两条通道各自最近一次的码，用来挡「同一封验证码既走短信又走邮件」。 */
    private var lastSmsCode = ""
    private var lastSmsAt = 0L
    private var lastMailCode = ""
    private var lastMailAt = 0L

    private val missedAt = HashMap<String, Long>()

    /** @return true 表示这条该处理；false 表示窗口内已经处理过同一条。 */
    @Synchronized
    fun accept(body: String, sender: String, code: String, now: Long, fromMail: Boolean = false): Boolean {
        val duplicated = withinWindow(now, lastAt, WINDOW_MILLIS) &&
            ((sender == lastSender && code == lastCode) || body == lastBody)
        if (duplicated) return false
        // 邮件：通知监听和 IMAP 轮询会各处理同一封，窗口必须比 30 秒长得多
        if (fromMail && code.isNotEmpty() && code == lastMailCode && withinWindow(now, lastMailAt, MAIL_REPEAT_WINDOW_MILLIS)) {
            return false
        }
        // 跨通道：同一个码刚从另一边来过，就没必要再来一遍
        val otherCode = if (fromMail) lastSmsCode else lastMailCode
        val otherAt = if (fromMail) lastSmsAt else lastMailAt
        if (code.isNotEmpty() && code == otherCode && withinWindow(now, otherAt, CROSS_CHANNEL_WINDOW_MILLIS)) {
            return false
        }

        lastCode = code
        lastSender = sender
        lastBody = body
        lastAt = now
        if (fromMail) {
            lastMailCode = code
            lastMailAt = now
        } else {
            lastSmsCode = code
            lastSmsAt = now
        }
        return true
    }

    /**
     * 「未识别」记录要不要写：同一发送方 10 分钟内只放一条。
     *
     * 不带这层限流的话，任何一条含「验证码」字样的营销短信都会往活动记录里塞一条，
     * 100 条上限几天就被刷满，真正要看的规则事件全被挤掉。
     */
    @Synchronized
    fun acceptMiss(sender: String, now: Long): Boolean {
        val key = sender.ifBlank { "SMS" }
        val prevAt = missedAt[key]
        if (prevAt != null && withinWindow(now, prevAt, MISS_WINDOW_MILLIS)) return false
        // 只做限流，不需要精确统计；表满了整张清掉比维护 LRU 划算
        if (missedAt.size >= MISS_MAX_SENDERS) missedAt.clear()
        missedAt[key] = now
        return true
    }

    /** 单测用：清掉记忆，避免用例之间互相影响。 */
    @Synchronized
    fun reset() {
        lastCode = ""
        lastSender = ""
        lastBody = ""
        lastAt = 0L
        lastSmsCode = ""
        lastSmsAt = 0L
        lastMailCode = ""
        lastMailAt = 0L
        missedAt.clear()
    }
}

/**
 * 两个时间戳的间隔是不是还在窗口内。
 *
 * 必须写成「不早于，且差小于窗口」。用 `now - then < window` 判断时，只要 `now` 比 `then`
 * 早，差值就是负数、永远满足条件，于是「重复」成立——用户手动把系统时间往回改、或者
 * 单调时钟因为重启被打回 0，第一条验证码就会被当成重复吞掉，而且完全没有任何提示。
 */
internal fun withinWindow(now: Long, then: Long, windowMillis: Long): Boolean =
    now >= then && now - then < windowMillis
