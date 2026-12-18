package io.github.hypercopy

import io.github.hypercopy.data.rules.CloudRuleError
import io.github.hypercopy.data.rules.CloudRuleException
import io.github.hypercopy.ui.pages.rules.cloudRuleErrorTextRes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 云端规则的失败提示必须是给人看的话，不能把 `CloudRuleError` 的枚举名直接甩到界面上。
 *
 * 以前错误卡和「下载失败」toast 都用 `CloudRuleException.message`，而那个 message 就是
 * `error.name`——中文界面上一句「NetworkError」，用户既不懂也无从下手。
 */
class CloudRuleErrorTextTest {

    @Test
    fun `五类失败各有各的说法`() {
        assertEquals(
            R.string.cloud_error_network,
            cloudRuleErrorTextRes(CloudRuleException(CloudRuleError.NetworkError)),
        )
        assertEquals(
            R.string.cloud_error_parse_failed,
            cloudRuleErrorTextRes(CloudRuleException(CloudRuleError.ParseFailed)),
        )
        assertEquals(
            R.string.cloud_error_download_failed,
            cloudRuleErrorTextRes(CloudRuleException(CloudRuleError.DownloadFailed)),
        )
        assertEquals(
            R.string.cloud_error_download_failed,
            cloudRuleErrorTextRes(CloudRuleException(CloudRuleError.MissingDownloadUrl)),
        )
        assertEquals(
            R.string.cloud_load_failed,
            cloudRuleErrorTextRes(CloudRuleException(CloudRuleError.LoadFailed)),
        )
    }

    @Test
    fun `不是云端异常就兜底成加载失败`() {
        assertEquals(R.string.cloud_load_failed, cloudRuleErrorTextRes(null))
        assertEquals(R.string.cloud_load_failed, cloudRuleErrorTextRes(IllegalStateException("boom")))
    }

    @Test
    fun `界面层不再直接显示异常消息`() {
        for (name in listOf("CloudRulesPage.kt", "CloudRulesDownloadFlow.kt")) {
            val file = File("src/main/java/io/github/hypercopy/ui/pages/rules/$name")
            if (!file.exists()) return
            val text = file.readText()
            assertTrue(
                "$name 又拿 CloudRuleException.message 当文案了",
                !text.contains("CloudRuleException)?.message") && !text.contains("error.message"),
            )
        }
    }
}
