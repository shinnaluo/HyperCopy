package io.github.hypercopy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * `b():` 那条日志里「图标」一栏的守卫。
 *
 * 这一行是排查复制直达最重要的一行：它说图标「有」还是「无」，直接决定下一步往哪查。
 * 但它曾经按 `decision.getIconUri()` 判断，而真正交出去的是 `iconUri()` 的返回值——
 * 后者先问系统的 `pm4.g(Context, int)`，拿不到才退回自拼的那份。自拼那份在多数机器上
 * 写不成功（FileProvider authority 跨进程），于是图标明明是好用的系统资源图，
 * 日志却一律打「无」，把人往错误的方向带。
 */
class CopyDirectIconLogTest {

    private val source: String = File(
        "src/main/java/io/github/hypercopy/hook/CopyDirectHook.java",
    ).let { if (it.exists()) it.readText() else "" }

    @Test
    fun `日志里的图标要报真正交出去的那个`() {
        assertTrue(
            "要按 iconUri 判断来源，不能再拿 decision.getIconUri() 当有没有图",
            source.contains("iconUri.equals(decision.getIconUri())"),
        )
        assertFalse(
            "decision.getIconUri() 只是自拼那份，用它在日志里报有无会系统性误报",
            source.contains("(decision.getIconUri() == null ? \"无\" : \"有\")"),
        )
    }

    @Test
    fun `先问系统资源再退回自拼`() {
        // 顺序反了就等于「图标有没有全看自拼那份能不能写成功」
        val body = source.substringAfter("private static String iconUri(")
        assertTrue("要先试系统自己的 g()", body.contains("iconOf.invoke(null, context, resId)"))
        assertTrue("g() 给不出时才退回自拼那份", body.contains("return decision.getIconUri();"))
    }
}
