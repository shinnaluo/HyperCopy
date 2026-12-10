package io.github.hypercopy.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.pages.systemlinkdetail.SystemLinkAppDetailPage

class SystemLinkAppDetailActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()
        if (packageName.isBlank()) {
            finish()
            return
        }
        val userId = intent.getIntExtra(EXTRA_USER_ID, 0)
        val appLabel = intent.getStringExtra(EXTRA_APP_LABEL).orEmpty()
        setContent {
            HyperCopyTheme(registryOwner = this@SystemLinkAppDetailActivity) {
                SystemLinkAppDetailPage(
                    packageName = packageName,
                    userId = userId,
                    appLabel = appLabel,
                    onBack = ::finish,
                )
            }
        }
    }

    companion object {
        const val EXTRA_PACKAGE_NAME = "package_name"
        const val EXTRA_USER_ID = "user_id"
        const val EXTRA_APP_LABEL = "app_label"
    }
}