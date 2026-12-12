package io.github.hypercopy.mail

import android.content.Context
import io.github.hypercopy.data.settings.SettingsRepository

/**
 * 哪些邮件客户端的通知可以捡验证码。
 *
 * 白名单而不是「所有应用」：通知监听拿到的是全机通知，什么都看一遍既费电也越界。
 *
 * 内置这份覆盖常见的几家。国产 ROM 自带的邮件 App 包名各不相同、还会随版本换，
 * 穷举不现实，所以另留一个「追加包名」的入口（见设置里的邮箱详情页），
 * 用户填一个就生效，不用等发版。
 */
object MailPackages {

    /** 内置白名单：包名 → 活动记录里显示的名字。 */
    private val BUILT_IN = linkedMapOf(
        MailCodeAccess.QQ_MAIL_PACKAGE to "QQ邮箱",
        "com.tencent.foxmail" to "Foxmail",
        "com.netease.mail" to "网易邮箱",
        "com.google.android.gm" to "Gmail",
        "com.microsoft.office.outlook" to "Outlook",
        "com.android.email" to "系统邮件",
        "com.samsung.android.email.provider" to "三星邮件",
        "com.huawei.email" to "华为邮件",
        "com.hihonor.email" to "荣耀邮件",
        "com.vivo.email" to "vivo 邮件",
        "com.oppo.email" to "OPPO 邮件",
    )

    /** 逗号、顿号、分号、空格、换行都当分隔符：用户粘贴一串包名时不用管格式。 */
    fun parse(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split(',', '，', '、', ';', '；', ' ', '\n', '\r', '\t')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .distinct()
    }

    /**
     * 这个包名要不要处理，要的话返回给用户看的来源名。
     *
     * 内置的直接用中文名；用户追加的优先取 App 自己声明的名字，取不到就退回包名——
     * 至少让活动记录里能看出是谁。
     */
    fun labelFor(context: Context, packageName: String): String? {
        BUILT_IN[packageName]?.let { return it }
        val extra = parse(SettingsRepository(context).readMailExtraPackages())
        if (extra.none { it == packageName }) return null
        return appLabel(context, packageName) ?: packageName
    }

    private fun appLabel(context: Context, packageName: String): String? {
        val packageManager = context.packageManager
        return runCatching {
            val info = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrNull()?.takeIf { it.isNotBlank() }
    }
}