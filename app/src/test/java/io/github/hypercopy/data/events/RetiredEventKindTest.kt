package io.github.hypercopy.data.events

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 删掉的事件类型要能被认出来，别被当成「未命中」。
 *
 * 1.3.0 去掉 Shizuku 监听时一并删了 `MonitorRestarted` / `MonitorStopped`。老版本写进
 * 记录文件里的这两类，如果只是让 `fromName` 回落到 `NoMatch`，记录页会把「监听重启过」
 * 显示成「未命中」，下一次落盘还会把假类型永久写回去。这里钉住「认得出、且不影响现存类型」。
 */
class RetiredEventKindTest {

    @Test
    fun `已删除的监听事件类型能被认出来`() {
        assertTrue(EventKind.retired("MonitorRestarted"))
        assertTrue(EventKind.retired("MonitorStopped"))
    }

    @Test
    fun `现存的类型一个都不能被当成已退役`() {
        // 用枚举自己遍历，以后加了新类型也自动被这条守住
        EventKind.entries.forEach { kind ->
            assertFalse("$kind 被误判成已退役", EventKind.retired(kind.name))
        }
    }

    @Test
    fun `不认识的类型仍按未命中处理，不当作已退役`() {
        // 未来版本可能写进新类型：降级成 NoMatch 可以接受（至少能看见一条），但别悄悄丢掉
        assertFalse(EventKind.retired("SomeFutureKind"))
        assertTrue(EventKind.fromName("SomeFutureKind") == EventKind.NoMatch)
    }
}
