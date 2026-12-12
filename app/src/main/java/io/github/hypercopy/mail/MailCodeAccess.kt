package io.github.hypercopy.mail

import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.provider.Settings
import io.github.hypercopy.ui.framework.openNotificationListenerSettings

/**
 * 邮箱验证码通道的授权入口。
 *
 * 主通道是「通知监听」而不是 IMAP：邮箱验证码邮件到达时，QQ 邮箱等 App 自己会弹一条通知，
 * 通知里就带着「验证码 123456」这一行，读通知比后台轮询收件箱省电得多，也不用让用户
 * 在 App 里存一个邮箱密码。
 *
 * IMAP 是兜底（[MailCodePoller]）：只有在用户关掉了邮件 App 的通知、或者通知里没带验证码时
 * 才需要它，因此要求用户显式去详情页填一次授权码。
 */
object MailCodeAccess {
    /** QQ 邮箱客户端包名。IMAP 只支持它，首页那条提醒也只针对它。 */
    const val QQ_MAIL_PACKAGE = "com.tencent.androidqqmail"

    /** AppOps 里「能否发通知」这一项的 op 名；公开 SDK 没给常量，只能写字面量。 */
    private const val OP_POST_NOTIFICATION = "android:post_notification"

    /** 系统设置里「通知使用权」是否已经给了本应用。 */
    fun isGranted(context: Context): Boolean {
        val expected = ComponentName(context, MailCodeNotificationListener::class.java)
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            "enabled_notification_listeners",
        ) ?: return false
        return enabled.split(':').any { entry ->
            ComponentName.unflattenFromString(entry) == expected
        }
    }

    /** 跳到系统的「通知使用权」列表页；Intent 统一在 SystemIntents 里，这里只做转发。 */
    fun openSettings(context: Context) = openNotificationListenerSettings(context)

    /**
     * QQ 邮箱 App 自己的通知被关掉了吗。
     *
     * 这条路是主通道：邮件 App 不弹通知，通知监听就什么都收不到，只能退到 IMAP 轮询。
     * @return null 表示没装 QQ 邮箱，无需提示。
     */
    fun qqMailNotificationsBlocked(context: Context): Boolean? {
        val packageManager = context.packageManager
        val info = runCatching {
            packageManager.getApplicationInfo(QQ_MAIL_PACKAGE, 0)
        }.getOrNull() ?: return null
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return null
        val mode = runCatching {
            // 用字面量而不是 AppOpsManager.OPSTR_POST_NOTIFICATION：那个常量是系统 API，
            // 公开 SDK 里没有，编译期解析不到
            appOps.unsafeCheckOpNoThrow(
                OP_POST_NOTIFICATION,
                info.uid,
                QQ_MAIL_PACKAGE,
            )
        }.getOrNull() ?: return null
        return mode == AppOpsManager.MODE_IGNORED || mode == AppOpsManager.MODE_ERRORED
    }

    /** 直接落到 QQ 邮箱 App 自己的通知设置页；打不开就退到应用详情。 */
    fun openMailAppNotificationSettings(context: Context) {
        runCatching {
            context.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, QQ_MAIL_PACKAGE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }.onFailure {
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:$QQ_MAIL_PACKAGE"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
        }
    }
}