package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 更新提示要有「跳过此版本」这一档。
 *
 * 以前弹窗只有「关闭 / 打开」：关掉只管这一次，下次冷启动照样弹同一个版本，
 * 用户不想升级就只能把「自动检查更新」整个关掉，等于新版本提醒也一起丢了。
 * 这里守住三件事：跳过记在哪个键上、弹之前有没有比过、按钮点了有没有写盘。
 */
class UpdateSkipVersionTest {

    private fun source(path: String): String? = File(path).takeIf { it.exists() }?.readText()

    @Test
    fun `跳过版本走 Config 常量且有读有写`() {
        val config = source("src/main/java/io/github/hypercopy/Config.kt") ?: return
        assertTrue(
            "跳过版本要有一个 prefs 键",
            config.contains("KEY_SKIPPED_UPDATE_VERSION"),
        )

        val repository = source("src/main/java/io/github/hypercopy/data/settings/SettingsRepository.kt") ?: return
        assertTrue(
            "读跳过版本要走 Config 里的键，别写裸字符串",
            repository.contains("getString(Config.KEY_SKIPPED_UPDATE_VERSION"),
        )
        assertTrue(
            "跳过版本要能写回 prefs",
            repository.contains("putString(Config.KEY_SKIPPED_UPDATE_VERSION"),
        )
    }

    @Test
    fun `弹窗之前先比跳过版本`() {
        val screen = source("src/main/java/io/github/hypercopy/ui/framework/AppScreen.kt") ?: return
        assertTrue(
            "检查到新版本要先比一次跳过记录，否则跳过等于没记",
            screen.contains("readSkippedUpdateVersion()") && screen.contains("skipped"),
        )
        assertTrue(
            "比跳过记录要和「有没有新版本」用同一把尺子，别直接比字符串",
            screen.contains("!isSameVersion(result.release.version, skipped)") &&
                !screen.contains("result.release.version != skipped"),
        )
        assertTrue(
            "弹窗状态要带上版本号，按钮才知道该记哪一版",
            screen.contains("version = result.release.version"),
        )
    }

    @Test
    fun `跳过按钮会写盘并给出反馈`() {
        val screen = source("src/main/java/io/github/hypercopy/ui/framework/AppScreen.kt") ?: return
        assertTrue(
            "点「跳过此版本」要把版本号存下来",
            screen.contains("persistSkippedUpdateVersion(version)"),
        )
        assertTrue(
            "跳过后要说明「不再提示这个版本」，否则用户不知道和「关闭」的区别",
            screen.contains("R.string.update_skipped"),
        )
    }

    @Test
    fun `中英文案都在`() {
        val zh = source("src/main/res/values/strings.xml") ?: return
        val en = source("src/main/res/values-en/strings.xml") ?: return
        listOf(zh, en).forEach { text ->
            assertTrue("缺 update_skip_version", text.contains("name=\"update_skip_version\""))
            assertTrue("缺 update_skipped", text.contains("name=\"update_skipped\""))
        }
    }
}
