package io.github.hypercopy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 活动记录页「复制这一行」只有一条路。
 *
 * 以前点击和长按各走一套：点击由 `JumpHistoryActivity` 拿着 `AppClipboard.copyVerified` 再复制一次、
 * toast 用「已复制链接 / 已复制验证码」，长按走页面里的 `copyText`、toast 用「已复制」。
 * 同一个动作两处实现，文案还会各自演化，改一处忘一处就会出现同一件事两种说法。
 * 这里钉住：页面不再接 `onEntryClick` / `onEventClick`，两条手势都落到页面内同一个 lambda。
 */
class JumpHistoryCopyPathTest {

    private val page = File("src/main/java/io/github/hypercopy/ui/pages/history/JumpHistoryPage.kt").readText()
    private val activity = File("src/main/java/io/github/hypercopy/ui/activities/JumpHistoryActivity.kt").readText()
    private val strings = File("src/main/res/values/strings.xml").readText()
    private val stringsEn = File("src/main/res/values-en/strings.xml").readText()

    @Test
    fun `页面不再对外接点击回调`() {
        assertFalse("不该再有 onEntryClick 参数", page.contains("onEntryClick"))
        assertFalse("不该再有 onEventClick 参数", page.contains("onEventClick"))
        assertTrue("跳转行的点击与长按都要走 copyLink", page.contains("onClick = { copyLink(entry) }"))
        assertTrue(page.contains("onLongClick = { copyLink(entry) }"))
    }

    @Test
    fun `事件行的点击与长按是同一个 lambda`() {
        assertTrue("事件行的两条手势都要用 copyOrNothing", page.contains("val copyOrNothing"))
        // 码行、短信行、其余事件行各一次：三处都用同一个 copyOrNothing，不再一行能点一行不能
        assertEquals(3, page.split("onClick = copyOrNothing").size - 1)
        assertEquals(3, page.split("onLongClick = copyOrNothing").size - 1)
    }

    @Test
    fun `Activity 不再自己复制一遍`() {
        assertFalse("Activity 里不该再有自己的复制实现", activity.contains("copyToClipboard"))
        assertFalse(activity.contains("AppClipboard"))
        assertFalse(activity.contains("jump_history_copied"))
        assertFalse(activity.contains("jump_history_code_copied"))
    }

    @Test
    fun `两条重复的复制文案已随实现一起清掉`() {
        listOf(strings, stringsEn).forEach { xml ->
            assertFalse("jump_history_copied 已无引用，应删掉", xml.contains("name=\"jump_history_copied\""))
            assertFalse("jump_history_code_copied 已无引用，应删掉", xml.contains("name=\"jump_history_code_copied\""))
            assertTrue("复制失败文案还被页面用着，不能顺手删", xml.contains("name=\"clipboard_copy_failed\""))
        }
    }
}
