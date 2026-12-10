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

    /** 「命中了关键词却没认出码」这种记录按发送方限流：同一家号码 10 分钟只记一条。 */
    private const val MISS_WINDOW_MILLIS = 10 * 60_000L

    private const val MISS_MAX_SENDERS = 32

    private var lastCode = ""
    private var lastSender = ""
    private var lastBody = ""
    private var lastAt = 0L

    private val missedAt = HashMap<String, Long>()

    /** @return true 表示这条该处理；false 表示窗口内已经处理过同一条。 */
    @Synchronized
    fun accept(body: String, sender: String, code: String, now: Long): Boolean {
        val duplicated = now - lastAt < WINDOW_MILLIS &&
            ((sender == lastSender && code == lastCode) || body == lastBody)
        if (duplicated) return false
        lastCode = code
        lastSender = sender
        lastBody = body
        lastAt = now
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
        if (prevAt != null && now - prevAt in 0 until MISS_WINDOW_MILLIS) return false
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
        missedAt.clear()
    }
}