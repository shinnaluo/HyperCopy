package io.github.hypercopy

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * cue 改写「写进去了没有」必须能被上层看见。
 *
 * `CopyDirectCue.write` 以前是 void：找不到 `f5c.d(t62,Object)` 直接返回，反射异常被 catch
 * 吞掉，`rewrite` 随后无条件打「copy direct cue: X -> Y，标题=…」并落一条探针。结果是
 * 探针和日志都说改写成功，气泡却还是系统选的那个 App——查日志的人会一路往 hook、
 * 作用域、字段名上找，唯独想不到「写根本没成功」。
 */
class CopyDirectCueWriteTest {

    private val raw: String = File(
        "src/main/java/io/github/hypercopy/hook/CopyDirectCue.java",
    ).let { if (it.exists()) it.readText() else "" }

    private val source: String = raw
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("//[^\\n]*"), "")

    @Test
    fun `write 必须回报成败`() {
        assertTrue(
            "write 又变回 void 了，成败就没法往上报",
            source.contains("private static boolean write(Object cue, Object key, String value)"),
        )
        assertTrue("命中方法后要 return true", source.contains("method.invoke(cue, key, value);\n                return true;"))
        assertTrue("反射失败要返回 false", source.contains("return false;"))
    }

    @Test
    fun `目标包没写进去就整条放行`() {
        assertTrue(
            "packageKey 写失败必须 return original，否则会给系统原来那个 App 改名",
            source.contains("if (!write(cue, packageKey, decision.getPackageName()))"),
        )
        // 四项写入都必须检查返回值，不能有裸调用
        assertEquals(
            "四项写入都应走 !write(...) 判定",
            4,
            Regex("!write\\(cue,").findAll(source).count(),
        )
        assertTrue(
            "写失败要留 WARN，不能静默",
            source.contains("copy direct cue: 目标包写不进，放行 "),
        )
    }
}
