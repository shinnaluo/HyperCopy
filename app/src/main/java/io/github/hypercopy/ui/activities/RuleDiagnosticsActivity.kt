package io.github.hypercopy.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.hypercopy.R
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.framework.PageTopInset
import io.github.hypercopy.ui.framework.SecondaryPageScaffold
import io.github.hypercopy.ui.pages.diagnostics.DiagnosticsPage

class RuleDiagnosticsActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HyperCopyTheme(registryOwner = this@RuleDiagnosticsActivity) {
                SecondaryPageScaffold(
                    title = stringResource(R.string.settings_diagnostics),
                    onBack = ::finish,
                ) { paddingValues, scrollModifier ->
                    DiagnosticsPage(
                        modifier = scrollModifier,
                        topContentPadding = paddingValues.calculateTopPadding() + PageTopInset,
                        bottomContentPadding = paddingValues.calculateBottomPadding() + 16.dp,
                    )
                }
            }
        }
    }
}
