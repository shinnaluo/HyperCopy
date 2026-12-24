package io.github.hypercopy.clipboard.privileged

import io.github.hypercopy.HyperLog.TAG
import io.github.hypercopy.HyperLog
import java.util.concurrent.TimeUnit

data class ShellResult(val exitCode: Int, val output: String)

/**
 * 需要 root 才能跑的那几条命令（`am start`、`pm path`、`pm list users`、`pm enable`）。
 *
 * 只有一条路：`su -c`。以前还有一条 Shizuku（fork `app_process`）的旁路——
 * 那条路要用户额外装 Shizuku 并授权、每次 fork 还要等它就绪，换来的是「没有 root 也能用」，
 * 而这套模块本身跑在 LSPosed 上，没有 root 根本装不上。留着它只是多一份要维护的分支。
 */
object PrivilegedShell {
    private const val TIMEOUT_SECONDS = 8L

    fun run(command: String): ShellResult {
        return runCatching {
            HyperLog.d(TAG, "privileged shell root: ${command.redactedShellCommand()}")
            val process = ProcessBuilder("su", "-c", command).redirectErrorStream(true).start()

            val finished = process.waitFor(TIMEOUT_SECONDS, TimeUnit.SECONDS)
            if (!finished) {
                runCatching { process.destroyForcibly() }
                HyperLog.d(TAG, "privileged shell timeout: ${command.redactedShellCommand()}")
                return ShellResult(-1, "timeout")
            }

            val output = runCatching { process.inputStream.bufferedReader().use { it.readText() } }
                .getOrElse { throwable ->
                    HyperLog.d(TAG, "privileged shell read stdout failed", throwable)
                    ""
                }
            val exitCode = runCatching { process.exitValue() }
                .getOrElse { throwable ->
                    HyperLog.d(TAG, "privileged shell exitValue failed", throwable)
                    -1
                }
            if (exitCode != 0) HyperLog.d(TAG, "privileged shell failed code=$exitCode output=${output.take(300)}")
            ShellResult(exitCode, output)
        }.getOrElse { throwable ->
            HyperLog.d(TAG, "privileged shell exception: ${command.redactedShellCommand()}", throwable)
            ShellResult(-1, throwable.message.orEmpty())
        }
    }

    private fun String.redactedShellCommand(): String {
        return replace(Regex("(-d\\s+)'[^']*'")) { match -> "${match.groupValues[1]}'<redacted>'" }
            .replace(Regex("(--es\\s+'[^']+'\\s+)'[^']*'")) { match -> "${match.groupValues[1]}'<redacted>'" }
    }
}
