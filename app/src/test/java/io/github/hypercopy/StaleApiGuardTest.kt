package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * 两处「编译器已经提醒、但一直留着」的写法，别再写回去。
 *
 * 一是 `when` 上的 `else`：分流之后分支已经写全，留个 `else -> null` 等于给以后新加的枚举值
 * 开了个后门——新增一档 `RuleActionMode` 时编译器不会报错，那条规则只会静默变成「没有跳转意图」。
 *
 * 二是 `getParcelableExtra(name)` 这个泛型版：入参类型靠调用点猜，取到的对象类型不对时直接抛
 * `ClassCastException`。API 33 起有带 `Class` 的重载，minSdk 就是 33，没有理由再用旧的。
 */
class StaleApiGuardTest {

    private fun source(path: String): String? = File(path).takeIf { it.exists() }?.readText()

    @Test
    fun `候选用 when 不留 else 兜底`() {
        val text = source("src/main/java/io/github/hypercopy/clipboard/handling/ClipboardTextHandler.kt") ?: return
        val start = text.indexOf("private fun buildAlternatives")
        if (start < 0) return
        val block = text.substring(start, minOf(text.length, start + 2200))
        assertFalse(
            "留 else 会让新增的 actionMode 被静默当成「没有跳转意图」",
            block.contains("else -> null"),
        )
    }

    @Test
    fun `取分享文件用类型化的 Parcelable 重载`() {
        val text = source("src/main/java/io/github/hypercopy/ui/framework/MainActivity.kt") ?: return
        assertFalse(
            "getParcelableExtra(name) 不带 Class，类型不对就 ClassCastException",
            text.contains("intent.getParcelableExtra(Intent.EXTRA_STREAM)"),
        )
    }
}
