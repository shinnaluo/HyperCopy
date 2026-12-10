package io.github.hypercopy.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.pages.rules.RuleBrowserPage

class RuleBrowserActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HyperCopyTheme(registryOwner = this@RuleBrowserActivity) {
                RuleBrowserPage(onBack = ::finish)
            }
        }
    }
}