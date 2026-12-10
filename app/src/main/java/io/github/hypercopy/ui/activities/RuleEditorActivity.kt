package io.github.hypercopy.ui.activities

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import io.github.hypercopy.data.rules.ruleCategoryFromValue
import io.github.hypercopy.ui.framework.HyperCopyTheme
import io.github.hypercopy.ui.pages.rules.RuleEditorPage

class RuleEditorActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HyperCopyTheme(registryOwner = this@RuleEditorActivity) {
                RuleEditorPage(
                    ruleId = intent.getStringExtra(EXTRA_RULE_ID).orEmpty(),
                    initialCategory = ruleCategoryFromValue(intent.getStringExtra(EXTRA_CATEGORY).orEmpty()),
                    initialSourceUrl = intent.getStringExtra(EXTRA_SOURCE_URL).orEmpty(),
                    initialTargetUrl = intent.getStringExtra(EXTRA_TARGET_URL).orEmpty(),
                    onBack = ::finish,
                )
            }
        }
    }

    companion object {
        const val EXTRA_SOURCE_URL = "source_url"
        const val EXTRA_TARGET_URL = "target_url"
        const val EXTRA_RULE_ID = "rule_id"
        const val EXTRA_CATEGORY = "category"
    }
}