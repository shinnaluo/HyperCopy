package io.github.hypercopy.data.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.hypercopy.Config

/**
 * 邮箱验证码那一摊配置：账号、授权码、IMAP 轮询游标、轮询状态、附加监听包名、图片识别开关。
 *
 * 这些东西原来混在 [SettingsRepository] 里，那边本来就要管剪贴板、短信、桌面图标、云规则、
 * 导入导出，光邮箱一段就占了五分之一，改一处邮箱逻辑要在大文件里翻半天。
 * 拆出来之后 SettingsRepository 只留同名转发，调用方不用改。
 */
class MailAccountStore(private val context: Context) {

    /** 邮箱验证码总开关，和短信那条互不影响。 */
    fun readMailCodeEnabled(): Boolean {
        return preferences().getBoolean(Config.KEY_MAIL_CODE_ENABLED, Config.DEFAULT_MAIL_CODE_ENABLED)
    }

    fun persistMailCodeEnabled(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_MAIL_CODE_ENABLED, value) }
    }

    fun readMailQqAddress(): String {
        return preferences().getString(Config.KEY_MAIL_QQ_ADDRESS, "").orEmpty()
    }

    fun persistMailQqAddress(value: String) {
        preferences().edit { putString(Config.KEY_MAIL_QQ_ADDRESS, value.trim()) }
    }

    /** 授权码：只在这里读写，日志和界面一律走脱敏形式，不要直接打印原文。 */
    fun readMailQqAuthCode(): String {
        return preferences().getString(Config.KEY_MAIL_QQ_AUTH_CODE, "").orEmpty()
    }

    fun persistMailQqAuthCode(value: String) {
        preferences().edit { putString(Config.KEY_MAIL_QQ_AUTH_CODE, value.trim()) }
    }

    fun readMailLastPollAt(): Long {
        return preferences().getLong(Config.KEY_MAIL_LAST_POLL_AT, 0L)
    }

    fun persistMailLastPollAt(value: Long) {
        preferences().edit { putLong(Config.KEY_MAIL_LAST_POLL_AT, value) }
    }

    fun readMailLastUid(): Long {
        return preferences().getLong(Config.KEY_MAIL_LAST_UID, 0L)
    }

    fun persistMailLastUid(value: Long) {
        preferences().edit { putLong(Config.KEY_MAIL_LAST_UID, value) }
    }

    /** 游标所属的 UIDVALIDITY；0 表示还没记过（老版本升上来就是 0）。 */
    fun readMailUidValidity(): Long {
        return preferences().getLong(Config.KEY_MAIL_UID_VALIDITY, 0L)
    }

    fun persistMailUidValidity(value: Long) {
        preferences().edit { putLong(Config.KEY_MAIL_UID_VALIDITY, value.coerceAtLeast(0L)) }
    }

    fun readMailStatus(): String {
        return preferences().getString(Config.KEY_MAIL_STATUS, Config.MAIL_STATUS_NONE)
            ?: Config.MAIL_STATUS_NONE
    }

    fun readMailStatusAt(): Long {
        return preferences().getLong(Config.KEY_MAIL_STATUS_AT, 0L)
    }

    /**
     * 连续多少轮没取到新邮件。
     *
     * 只用来决定下一次隔多久（见 [io.github.hypercopy.mail.MailPollPolicy]）；读不到就当 0，
     * 最坏结果只是多查一轮，不会影响功能。
     */
    fun readMailEmptyStreak(): Int {
        return preferences().getInt(Config.KEY_MAIL_EMPTY_STREAK, 0)
    }

    fun persistMailEmptyStreak(value: Int) {
        preferences().edit { putInt(Config.KEY_MAIL_EMPTY_STREAK, value.coerceAtLeast(0)) }
    }

    /**
     * 息屏期间收到过新邮件通知，还没查。
     *
     * 息屏不跑轮询（省电、也不在后台连 TLS），但「这时候刚好到了封邮件」恰恰是最该看一眼的：
     * 用户马上就会解锁拿码。所以这里只记一个标记，等下一次亮屏的第一下补一次强查。
     */
    fun readMailUrgentPending(): Boolean {
        return preferences().getBoolean(Config.KEY_MAIL_URGENT_PENDING, false)
    }

    fun persistMailUrgentPending(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_MAIL_URGENT_PENDING, value) }
    }

    /** 结论和结论时间一起写：分开写会出现「状态新、时间旧」的错位。 */
    fun persistMailStatus(status: String, at: Long = System.currentTimeMillis()) {
        preferences().edit {
            putString(Config.KEY_MAIL_STATUS, status)
            putLong(Config.KEY_MAIL_STATUS_AT, at)
        }
    }

    /** IMAP 账号齐不齐：地址和授权码都填了才算能轮询。 */
    fun hasMailImapAccount(): Boolean = readMailQqAddress().isNotBlank() && readMailQqAuthCode().isNotBlank()

    /** 用户追加监听的邮件客户端包名，原文（逗号或换行分隔）。 */
    fun readMailExtraPackages(): String {
        return preferences().getString(Config.KEY_MAIL_EXTRA_PACKAGES, "").orEmpty()
    }

    fun persistMailExtraPackages(value: String) {
        preferences().edit { putString(Config.KEY_MAIL_EXTRA_PACKAGES, value.trim()) }
    }

    fun readMailOcrEnabled(): Boolean {
        return preferences().getBoolean(Config.KEY_MAIL_OCR_ENABLED, Config.DEFAULT_MAIL_OCR_ENABLED)
    }

    fun persistMailOcrEnabled(value: Boolean) {
        preferences().edit { putBoolean(Config.KEY_MAIL_OCR_ENABLED, value) }
    }

    private fun preferences(): SharedPreferences = settingsPreferences(context)
}
