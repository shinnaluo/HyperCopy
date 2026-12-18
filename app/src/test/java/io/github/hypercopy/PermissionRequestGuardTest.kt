package io.github.hypercopy

import io.github.hypercopy.ui.framework.shouldRequestPermission
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 权限申请只问一个问题：现在到底有没有。
 *
 * 以前每个开关各写一段：有的先查有没有授予，有的不查直接 `launch`；`minSdk` 是 33 之后，
 * `SDK_INT >= TIRAMISU` 这种判断永远是 true，留着只会让人以为还要照顾低版本。
 */
class PermissionRequestGuardTest {

    private fun read(path: String): String {
        val file = File(path)
        return if (file.exists()) file.readText() else ""
    }

    private val screen by lazy { read("src/main/java/io/github/hypercopy/ui/framework/AppScreen.kt") }
    private val settingsTab by lazy { read("src/main/java/io/github/hypercopy/ui/framework/AppSettingsTab.kt") }

    @Test
    fun `已授权就不再申请`() {
        assertFalse(shouldRequestPermission(granted = true))
        assertTrue(shouldRequestPermission(granted = false))
    }

    @Test
    fun `不再写恒真的 SDK 判断`() {
        if (screen.isEmpty() || settingsTab.isEmpty()) return
        assertFalse("minSdk=33，TIRAMISU 判断恒真", screen.contains("VERSION_CODES.TIRAMISU"))
        assertFalse("minSdk=33，TIRAMISU 判断恒真", settingsTab.contains("VERSION_CODES.TIRAMISU"))
    }

    @Test
    fun `通知权限申请只在统一入口里`() {
        if (settingsTab.isEmpty()) return
        assertEquals(1, occurrences(settingsTab, "notificationPermissionLauncher.launch("))
        // 一个在统一的申请动作里，一个在「验证码通知」那行的条件里；都走同一判断
        assertEquals(2, occurrences(settingsTab, "notificationPermissionNeeded(context)"))
    }

    @Test
    fun `打开邮箱验证码也会要通知权限`() {
        if (settingsTab.isEmpty()) return
        val mailBranch = settingsTab.substringAfter("onMailCodeEnabledChange = { enabled ->", "")
        if (mailBranch.isEmpty()) return
        val enabledBranch = mailBranch.substringBefore("} else {")
        assertTrue(
            "邮箱验证码主要出口是通知，开关打开时要申请",
            enabledBranch.contains("requestNotificationPermissionIfNeeded()"),
        )
    }

    private fun occurrences(haystack: String, needle: String): Int {
        var count = 0
        var index = haystack.indexOf(needle)
        while (index >= 0) {
            count++
            index = haystack.indexOf(needle, index + needle.length)
        }
        return count
    }
}
