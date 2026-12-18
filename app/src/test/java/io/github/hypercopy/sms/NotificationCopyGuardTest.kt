package io.github.hypercopy.sms

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「点通知本体只复制」这条路的源码守卫。
 *
 * 通知上的两个入口共用一份 id、共用 `cancelAfterFill`：填入那条路一直看返回值（失败就留通知 + toast），
 * 只复制这条路原来不看：特权写入失败（没开 Shizuku/root、appops 拦了后台写剪贴板）时通知照样被撤掉，
 * 剪贴板里却是空的——用户手里那条验证码就这么没了，也没有任何提示。
 */
class NotificationCopyGuardTest {

    private fun source(): String? {
        val file = File("src/main/java/io/github/hypercopy/sms/SmsCodeFillReceiver.kt")
        return if (file.exists()) file.readText() else null
    }

    @Test
    fun `复制失败时不撤通知并给提示`() {
        val text = source() ?: return
        val start = text.indexOf("if (copyOnly) {")
        assertTrue("没找到「只复制」分支", start >= 0)
        val end = text.indexOf("return@Thread", start).let { if (it < 0) text.length else it }
        val block = text.substring(start, end)
        val write = block.indexOf("val copied = PrivilegedClipboard.write(context, code)")
        val cancel = block.indexOf("cancelAfterFill(context, code)")
        assertTrue("要先拿到写入结果", write >= 0)
        assertTrue("撤通知必须排在拿到结果之后", cancel > write)
        assertTrue("写入失败要给可见提示", block.contains("clipboard_copy_failed"))
    }

    @Test
    fun `不再无条件撤通知`() {
        val text = source() ?: return
        assertTrue(
            "又在不看返回值的情况下直接撤通知了",
            !text.contains("PrivilegedClipboard.write(context, code)\n                    SmsCodeNotifier.cancelAfterFill"),
        )
    }
}
