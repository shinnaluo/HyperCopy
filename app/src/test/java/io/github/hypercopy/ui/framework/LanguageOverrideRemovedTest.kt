package io.github.hypercopy.ui.framework

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 应用语言切换在 v1.24 就撤掉了（只跟随系统），但读取链一直留着：
 * `Config.KEY_APP_LANGUAGE` → `SettingsRepository.readAppLanguage()` → `HyperCopyTheme` 里
 * 那层按 Locale 重造 Context 的包装。
 *
 * 危害不是「多几行代码」：老设备（或那个年代导出的备份）里若存着 `app_language = en`，
 * 界面会被强制包成英文渲染，而设置里已经没有开关能改回来——用户被一个改不掉的值锁住。
 * 这条守卫钉住整条链已删除，且遗留键会在 `applyDerivedSettings` 里被清掉。
 */
class LanguageOverrideRemovedTest {

    private fun source(path: String): String? {
        val file = File(path)
        return if (file.exists()) file.readText() else null
    }

    @Test
    fun `主题不再按语言重建 Context`() {
        val text = source("src/main/java/io/github/hypercopy/ui/framework/HyperCopyTheme.kt") ?: return
        assertFalse(text.contains("AppLanguage"))
        assertFalse(text.contains("createConfigurationContext"))
        assertFalse(text.contains("readAppLanguage"))
    }

    @Test
    fun `配置里不再有语言键`() {
        val text = source("src/main/java/io/github/hypercopy/Config.kt") ?: return
        assertFalse(text.contains("KEY_APP_LANGUAGE"))
        assertFalse(text.contains("APP_LANGUAGE_EN"))
    }

    @Test
    fun `设置仓库只保留清理遗留键的那一处`() {
        val text = source("src/main/java/io/github/hypercopy/data/settings/SettingsRepository.kt") ?: return
        assertFalse(text.contains("readAppLanguage"))
        // 遗留键仍要清，所以键名本身还留着
        assertTrue(text.contains("LEGACY_KEY_APP_LANGUAGE = \"app_language\""))
        assertTrue(text.contains("remove(LEGACY_KEY_APP_LANGUAGE)"))
    }
}
