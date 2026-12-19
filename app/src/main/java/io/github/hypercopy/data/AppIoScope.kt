package io.github.hypercopy.data

import io.github.hypercopy.HyperLog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * 应用级 IO 协程作用域。
 *
 * 给那种「没有 Compose 作用域可用、发出去也不用等结果」的后台活儿用（剪贴板重定向解析之类）。
 * 以前这些地方各起一个裸 `thread {}`，异常一抛就没了；改成协程后由 [CoroutineExceptionHandler]
 * 统一接住。SupervisorJob 保证一个任务炸掉不影响同 scope 的其它任务，寿命跟进程一致。
 *
 * 兜底的异常处理器不是可选项。协程里漏网的异常没有处理器时会交给线程的
 * `setDefaultUncaughtExceptionHandler`，而 Android 对任何线程都是同一套处理——直接
 * `FATAL EXCEPTION` 把整个进程干掉，用户正在用的界面跟着闪退。这个 scope 上的活儿全是
 * 「顺手做的」（跳转打不开时只拉起 App、触发索引同步、开机重排闹钟），失败顶多少一个功能，
 * 不该演成闪退，所以这里记一条日志就收手。取消（[CancellationException]）不算失败，不记。
 */
internal val AppIoScope: CoroutineScope = CoroutineScope(
    SupervisorJob() + Dispatchers.IO + CoroutineExceptionHandler { _, throwable ->
        if (throwable !is CancellationException) {
            HyperLog.w(HyperLog.TAG, "io task failed", throwable)
        }
    },
)
