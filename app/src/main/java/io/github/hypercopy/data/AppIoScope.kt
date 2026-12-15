package io.github.hypercopy.data

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * 应用级 IO 协程作用域。
 *
 * 给那种「没有 Compose 作用域可用、发出去也不用等结果」的后台活儿用（剪贴板重定向解析之类）。
 * 以前这些地方各起一个裸 `thread {}`，异常一抛就没了；改成协程后可以用 runCatching/CoroutineExceptionHandler
 * 统一接住。SupervisorJob 保证一个任务炸掉不影响同 scope 的其它任务，寿命跟进程一致。
 */
internal val AppIoScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
