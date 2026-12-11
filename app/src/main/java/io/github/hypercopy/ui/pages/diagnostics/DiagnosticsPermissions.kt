package io.github.hypercopy.ui.pages.diagnostics

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.data.settings.SettingsRepository
import io.github.hypercopy.ui.components.GroupHeader
import io.github.hypercopy.ui.framework.CardInnerPadding
import io.github.hypercopy.ui.framework.StatusColors
import io.github.hypercopy.ui.framework.areNotificationsEnabled
import io.github.hypercopy.ui.framework.isBatteryUnrestricted
import io.github.hypercopy.ui.framework.overlayGranted
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 权限自检：四件事一屏看完。
 *
 * 这些状态以前只在首页那几行里零散出现，出问题时要来回切页面确认；
 * 诊断页既然是「出问题先来这里」，就该先把「是不是权限没给」摆出来。
 */
@Composable
internal fun DiagnosticsPermissionCard() {
    val context = LocalContext.current
    val settingsRepository = remember { SettingsRepository(context) }

    Card {
        Column(
            modifier = Modifier.fillMaxWidth().padding(CardInnerPadding),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            GroupHeader(topPadding = 0.dp, text = stringResource(R.string.diagnostics_permissions))
            ProbeRow(
                title = stringResource(R.string.diagnostics_permission_notifications),
                ok = areNotificationsEnabled(context),
            )
            ProbeRow(
                title = stringResource(R.string.diagnostics_permission_battery),
                ok = isBatteryUnrestricted(context),
            )
            ProbeRow(
                title = stringResource(R.string.diagnostics_permission_overlay),
                ok = overlayGranted(context),
            )
            ProbeRow(
                title = stringResource(R.string.diagnostics_permission_mode),
                ok = true,
                detail = stringResource(
                    if (settingsRepository.isShizukuMode()) {
                        R.string.permission_shizuku_status
                    } else {
                        R.string.permission_root_status
                    },
                ),
            )
        }
    }
}

@Composable
private fun ProbeRow(title: String, ok: Boolean, detail: String? = null) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            text = title,
            style = MiuixTheme.textStyles.body1,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = detail ?: stringResource(if (ok) R.string.permission_granted else R.string.permission_missing),
            style = MiuixTheme.textStyles.body2,
            color = if (ok) MiuixTheme.colorScheme.onSurfaceVariantSummary else StatusColors.Warning,
        )
    }
}