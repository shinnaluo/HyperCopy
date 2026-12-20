package io.github.hypercopy.ui.activities

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import io.github.hypercopy.R
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.mail.MailCodeAccess
import io.github.hypercopy.mail.setMailCodeEnabled
import io.github.hypercopy.ui.framework.PageBottomInset
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.framework.PageTopInset
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.framework.appColorModeFromValue
import io.github.hypercopy.ui.framework.notificationPermissionNeeded
import io.github.hypercopy.ui.pages.mailcode.MailCodePage

/** 邮箱验证码详情页的外壳：设置列表里点那一行进来的。 */
class MailCodeActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val settingsRepository = remember { SettingsRepository(applicationContext) }
            // 这一页不改主题，读一次就够；改主题在设置页的「主题」里
            val colorMode = remember(settingsRepository) {
                appColorModeFromValue(settingsRepository.readColorMode())
            }
            // 开关打开时顺手要一次通知权限：这一页以前只能改配置，开关在上一层，
            // 从首页「授权码失效」的提醒直接进来时会找不到地方开启
            val notificationLauncher = rememberLauncherForActivityResult(
                ActivityResultContracts.RequestPermission(),
            ) { }
            HyperCopyTheme(registryOwner = this@MailCodeActivity, colorMode = colorMode) {
                SecondaryPageScaffold(
                    title = stringResource(R.string.settings_mail_code),
                    onBack = ::finish,
                ) { paddingValues, scrollModifier ->
                    MailCodePage(
                        modifier = scrollModifier,
                        onOpenNotificationAccess = { MailCodeAccess.openSettings(this@MailCodeActivity) },
                        onOpenMailAppNotifications = {
                            MailCodeAccess.openMailAppNotificationSettings(this@MailCodeActivity)
                        },
                        onMailCodeEnabledChange = { enabled ->
                            setMailCodeEnabled(this@MailCodeActivity, enabled)
                            if (enabled && notificationPermissionNeeded(this@MailCodeActivity)) {
                                notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                        topContentPadding = paddingValues.calculateTopPadding() + PageTopInset,
                        bottomContentPadding = paddingValues.calculateBottomPadding() + PageBottomInset,
                    )
                }
            }
        }
    }
}