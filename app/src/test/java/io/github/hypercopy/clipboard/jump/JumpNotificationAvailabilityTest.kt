package io.github.hypercopy.clipboard.jump

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「这次跳转到底发不发通知」的判定。
 *
 * 三个条件任何一个不成立，通知都会被系统默默丢掉：岛不出现、没人能点，pending 到点自己过期，
 * 用户看到的只是「复制了一下，什么都没发生」。判定不成立时必须退回直接跳转。
 */
class JumpNotificationAvailabilityTest {

    @Test
    fun postsWhenEverythingIsAllowed() {
        assertTrue(shouldPostJumpNotification(permissionGranted = true, notificationsEnabled = true, channelImportance = 4))
    }

    @Test
    fun fallsBackWithoutRuntimePermission() {
        assertFalse(shouldPostJumpNotification(permissionGranted = false, notificationsEnabled = true, channelImportance = 4))
    }

    @Test
    fun fallsBackWhenNotificationsSwitchedOff() {
        // 运行时权限已给，但用户在系统设置里把整个 App 的通知关了
        assertFalse(shouldPostJumpNotification(permissionGranted = true, notificationsEnabled = false, channelImportance = 4))
    }

    @Test
    fun fallsBackWhenChannelIsBlocked() {
        assertFalse(shouldPostJumpNotification(permissionGranted = true, notificationsEnabled = true, channelImportance = 0))
    }

    @Test
    fun missingChannelCountsAsAvailable() {
        // 首次使用时渠道还没建，交给 createChannel 之后再发
        assertTrue(shouldPostJumpNotification(permissionGranted = true, notificationsEnabled = true, channelImportance = null))
    }
}
