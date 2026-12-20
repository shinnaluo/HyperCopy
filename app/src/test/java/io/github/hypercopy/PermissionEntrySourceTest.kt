package io.github.hypercopy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 「当前有没有这个权限」只许问一处。
 *
 * `PermissionRequests.kt` 的注释写着运行时权限的判断只在这里，实际却有四处各自调
 * `ContextCompat.checkSelfPermission`（首页两处、通知渠道、跳转协调器）。判断散开以后，
 * 加一个权限或改一条规则时只要漏掉一处，就会出现「申请了却不看它」或者
 * 「看了却从来没申请过」——两种都不会报错，只会表现为某个功能没反应。
 *
 * Shizuku 那条不算：它问的是 Shizuku 自己的授权，不是 Android 运行时权限。
 */
class PermissionEntrySourceTest {

    private val main = File("src/main/java")

    private fun sources(): List<Pair<String, String>> =
        main.walkTopDown()
            .filter { it.isFile && (it.name.endsWith(".kt") || it.name.endsWith(".java")) }
            .map { it.name to it.readText() }
            .toList()

    @Test
    fun `运行时权限检查只有 PermissionRequests 一处`() {
        val callers = sources()
            .filter { (_, text) -> text.contains("ContextCompat.checkSelfPermission") }
            .map { it.first }
            .sorted()
        assertEquals("只该有 PermissionRequests.kt 直接问系统", listOf("PermissionRequests.kt"), callers)
    }

    @Test
    fun `通知与短信判断都走同一个入口`() {
        val needed = listOf(
            "HomePage.kt",
            "AppNotificationChannels.kt",
            "PendingJumpCoordinator.kt",
        )
        val map = sources().toMap()
        for (name in needed) {
            val text = map[name]
            assertTrue("$name 读不到", text != null)
            assertTrue("$name 该走 isPermissionGranted", text!!.contains("isPermissionGranted("))
            assertFalse("$name 不该自己比 PERMISSION_GRANTED", text.contains("PackageManager.PERMISSION_GRANTED"))
        }
    }
}
