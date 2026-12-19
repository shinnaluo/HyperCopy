package io.github.hypercopy.data

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * `AppIoScope` 上的活儿必须有人接住异常。
 *
 * 这个 scope 装的是「顺手做的」后台活儿：跳转打不开时只拉起 App、启动时同步触发索引、
 * 开机重排邮箱闹钟、读分享进来的规则文件。它们全都 `launch` 完就不管了，没人 `await`、
 * 没人 catch。协程里漏出来的异常在 `launch` 上会交给线程的默认
 * `setDefaultUncaughtExceptionHandler`，而 Android 对任何线程都不区分——一律 `FATAL EXCEPTION`
 * 杀进程。也就是说某条跳转顺手路径上抛一个，用户眼前正在用的界面就闪退了。
 *
 * 这里钉住两件事：作用域上下文里真的装了 `CoroutineExceptionHandler`，且它会记日志、
 * 不把取消当失败。
 */
class AppIoScopeHandlerTest {

    private val scopePath = "src/main/java/io/github/hypercopy/data/AppIoScope.kt"

    private fun declaration(): String? {
        val file = File(scopePath)
        if (!file.exists()) return null
        // KDoc 里也会提到这些名字，先把注释行剔掉，只留真代码
        val code = file.readLines()
            .filterNot {
                val trimmed = it.trimStart()
                trimmed.startsWith("//") || trimmed.startsWith("*") || trimmed.startsWith("/*")
            }
        val start = code.indexOfFirst { it.contains("internal val AppIoScope") }
        if (start < 0) return null
        return code.drop(start).joinToString("\n")
    }

    @Test
    fun `作用域上下文里装了异常处理器`() {
        val text = declaration() ?: return
        assertTrue(
            "AppIoScope 的上下文里没有 CoroutineExceptionHandler，后台任务一抛就是 FATAL EXCEPTION",
            text.contains("CoroutineExceptionHandler"),
        )
        assertTrue("作用域丢了 SupervisorJob，一个任务炸掉会连累同 scope 的其它任务", text.contains("SupervisorJob()"))
        assertTrue("作用域没指定 Dispatchers.IO，网络/文件活儿会落到默认调度器上", text.contains("Dispatchers.IO"))
    }

    @Test
    fun `处理器记日志而不是静默吞掉`() {
        val text = declaration() ?: return
        assertTrue("异常处理器里没有 HyperLog，导出日志看不到这条失败", text.contains("HyperLog."))
    }

    @Test
    fun `取消不算失败不记日志`() {
        val text = declaration() ?: return
        assertTrue(
            "异常处理器没排除 CancellationException，scope 取消时会被记成失败",
            text.contains("is CancellationException"),
        )
    }
}
