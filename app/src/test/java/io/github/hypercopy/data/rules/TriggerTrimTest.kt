package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 触发正则的首尾 `.*` 裁剪。
 *
 * 这份实现被三处共用：规则引擎（真正决定跳不跳）、规则同步（下发给 system_server 粗筛）、
 * 诊断页（解释为什么没命中）。任何一处用了不同的写法，就会出现「诊断说命中、实际不跳」。
 */
class TriggerTrimTest {

    @Test
    fun stripsBothEnds() {
        assertEquals("https?://pan\\.baidu\\.com/s/[A-Za-z0-9]+", trimTriggerWildcards(".*https?://pan\\.baidu\\.com/s/[A-Za-z0-9]+.*"))
    }

    @Test
    fun stripsLeadingOnly() {
        assertEquals("foo", trimTriggerWildcards(".*foo.*"))
        assertEquals("abc", trimTriggerWildcards(".*abc"))
    }

    @Test
    fun stripsTrailingOnly() {
        assertEquals("abc", trimTriggerWildcards("abc.*"))
    }

    @Test
    fun keepsAnchoredPatternsAsIs() {
        // 带 ^ / $ 的正则去掉首尾 .* 会改变语义（^ 之后的位置、$ 之前的结尾），一律原样保留
        assertEquals("^abc", trimTriggerWildcards("^abc"))
        assertEquals("abc$", trimTriggerWildcards("abc$"))
        assertEquals("^.*abc.*$", trimTriggerWildcards("^.*abc.*$"))
    }

    @Test
    fun allWildcardsFallsBackToOriginal() {
        // 全是 .* 的话裁完就空了，空正则会匹配一切——退回原文，别悄悄放宽
        assertEquals(".*", trimTriggerWildcards(".*"))
        assertEquals(".*.*", trimTriggerWildcards(".*.*"))
    }

    @Test
    fun keepsLazyQuantifierIntact() {
        // 惰性量词 `.*?` 不能裁成 `?`：那样正则直接编译失败，规则会静默地永不命中
        assertEquals(".*?taobao", trimTriggerWildcards(".*?taobao"))
        assertEquals("abc.*?", trimTriggerWildcards("abc.*?"))
        // 尾部的 `.*` 依然可以裁（`.*?foo.*` 与 `.*?foo` 等价），只保住前缀那个惰性量词
        assertEquals(".*?foo", trimTriggerWildcards(".*?foo.*"))
        // 裁完必须还能编译成合法正则
        java.util.regex.Pattern.compile(trimTriggerWildcards(".*?taobao"))
    }
}
