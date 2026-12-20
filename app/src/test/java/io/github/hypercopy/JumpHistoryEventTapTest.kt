package io.github.hypercopy

import io.github.hypercopy.data.events.EventEntry
import io.github.hypercopy.data.events.EventKind
import io.github.hypercopy.ui.pages.history.eventTapCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File

/**
 * 活动记录里点一条事件能拿走什么。
 *
 * 以前只有验证码行可点（点一下复制码），其余事件行的 `onClick` 是 null：一行长得和上面那条一模一样，
 * 点下去却什么都不发生，而说明常常长到被省略号截断，想看完只能长按复制再粘到别处看。
 * 这里钉住新的口径：有码给码，没码给说明，两处都空就不留点击位。
 */
class JumpHistoryEventTapTest {

    private fun event(detail: String, code: String? = null) = EventEntry(
        at = 1_700_000_000_000L,
        kind = EventKind.Matched,
        detail = detail,
        code = code,
    )

    @Test
    fun `有验证码时点一下拿走的是码，不是说明`() {
        // 说明里写着规则名和来源，用户点这一行的目的只有那个码
        assertEquals("123456", eventTapCopy(event(detail = "验证码 · 招商银行", code = "123456")))
    }

    @Test
    fun `没有码时点一下拿走说明`() {
        assertEquals(
            "命中规则 网盘类·夸克云取 · com.quark.browser",
            eventTapCopy(event("命中规则 网盘类·夸克云取 · com.quark.browser")),
        )
    }

    @Test
    fun `码是空白串时退回说明`() {
        // 空白码不是码：直接取 code 会把 detail 挡住，点一下什么都没拿到
        assertEquals("跳过 · 同 App 不跳", eventTapCopy(event("跳过 · 同 App 不跳", code = "  ")))
    }

    @Test
    fun `两处都空时不留点击位`() {
        // 这时点击只会弹一句「已复制」而剪贴板没变化，比点不动更糟
        assertNull(eventTapCopy(event("")))
        assertNull(eventTapCopy(event("   ", code = "")))
    }

    @Test
    fun `事件行的点击接上了复制，不再是 onClick = null`() {
        val page = File("src/main/java/io/github/hypercopy/ui/pages/history/JumpHistoryPage.kt").readText()
        val row = page.substringAfter("private fun EventRow(").substringBefore("private fun HistoryRow(")
        val elseBranch = row.substringAfter("} else {")
        assertEquals("非码事件那支必须挂 onClick", true, elseBranch.contains("onClick = copyOrNothing"))
        assertEquals("不该再有 onClick = null", false, elseBranch.contains("onClick = null"))
    }
}
