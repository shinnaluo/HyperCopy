package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 状态写入不许「先当成成功」。
 *
 * 复制直达的诊断页全靠这几处写入说话：`copy_direct_state` 说明模块有没有挂上，
 * `copy_direct_call` 说明系统到底调没调用。写失败被当成成功，界面上就会出现
 * 「装好了但系统从没调用过」这种假结论，比没写更糟——用户会照着假线索排错。
 */
class CopyDirectStateWriteTest {

    private val hook = File("src/main/java/io/github/hypercopy/hook/CopyDirectHook.java")
        .takeIf { it.exists() }?.readText().orEmpty()

    @Test
    fun `调用线索写成功之后才算是记过`() {
        // 旧写法先把 notedEntry 置 true 再写：commit 失败也不会再试，诊断页永远停在「没调用」
        assertTrue(hook.contains("if (!notedEntry && noteCalled(module, targetCode, requested))"))
        assertTrue(hook.contains("private static boolean noteCalled("))
        assertTrue(hook.contains(".commit();"))
    }

    @Test
    fun `写不进调用线索要如实返回 false`() {
        val body = hook.substringAfter("private static boolean noteCalled(")
            .substringBefore("private static void writeState(")
        assertTrue("catch 分支必须 return false", body.contains("return false;"))
    }

    @Test
    fun `读不出旧状态时宁可不写`() {
        // 读失败 ≠ 没有状态；当成空会把别的进程写好的 ok 覆盖成「没找到」
        val body = hook.substringAfter("private static void writeStateUnlessOk(")
            .substringBefore("private static void writeState(")
        assertTrue(body.contains("copy direct state read failed"))
        assertTrue("读失败要直接返回，不能往下写", body.contains("return;"))
        assertFalse("readState 把「读失败」和「没有值」混成一个 null，已经删掉", hook.contains("readState("))
    }
}
