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

    private var lastCode = ""
    private var lastSender = ""
    private var lastBody = ""
    private var lastAt = 0L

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

    /** 单测用：清掉记忆，避免用例之间互相影响。 */
    @Synchronized
    fun reset() {
        lastCode = ""
        lastSender = ""
        lastBody = ""
        lastAt = 0L
    }
}