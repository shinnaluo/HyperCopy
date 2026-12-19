package io.github.hypercopy.mail

import android.content.Context
import io.github.hypercopy.data.settings.SettingsRepository

/**
 * 邮箱验证码总开关的唯一写入点。
 *
 * 设置页那张卡和详情页顶部各有一个开关，两处「写盘 + 排/撤闹钟」必须完全一样：
 * 关掉直接 `cancel`（不绕 `schedule`——那边也会因为开关关着而撤，但读起来像
 * 「关掉了还排一轮」），打开则清掉退避，让下一轮按正常间隔排上。
 *
 * 通知权限不在里面申请：两处的申请入口一个在 composable、一个在 Activity，
 * 各自拿着自己的 launcher，这里只管状态与闹钟。
 */
internal fun setMailCodeEnabled(context: Context, enabled: Boolean) {
    val app = context.applicationContext
    SettingsRepository(app).persistMailCodeEnabled(enabled)
    if (enabled) MailCodePoller.resetBackoff(app) else MailCodePoller.cancel(app)
}
