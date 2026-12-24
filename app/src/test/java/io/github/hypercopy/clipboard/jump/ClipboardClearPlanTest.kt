package io.github.hypercopy.clipboard.jump

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 清剪贴板的尝试顺序：先 system_server，再 App 自己。
 *
 * 顺序反了后果不对称——App 在后台读不到剪贴板内容，只能盲清，
 * 用户在跳转那几百毫秒里复制的东西会被抹掉，所以它只能排最后。
 */
class ClipboardClearPlanTest {

    @Test
    fun `先走 LSPosed 再退 App`() {
        assertEquals(
            listOf(ClipboardClearPath.Lsposed, ClipboardClearPath.AppFallback),
            planClipboardClear(),
        )
    }
}
