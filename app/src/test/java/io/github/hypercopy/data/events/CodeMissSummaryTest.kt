package io.github.hypercopy.data.events

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 首页「错过 N 条」的计数单测。
 *
 * 同样只操作列表：判据是「验证码事件有没有 code」，不依赖 detail 文案，也不碰文件。
 */
class CodeMissSummaryTest {

    private fun smsMiss(detail: String) = EventEntry(
        at = 1L,
        kind = EventKind.SmsCode,
        detail = detail,
    )

    private fun smsOk(detail: String, code: String) = EventEntry(
        at = 1L,
        kind = EventKind.SmsCode,
        detail = detail,
        code = code,
    )

    @Test
    fun emptyHistoryHasNoMiss() {
        val summary = summarizeMisses(emptyList())
        assertEquals(0, summary.total)
        assertEquals(0, summary.imageMiss)
        assertFalse(summary.hasMiss)
    }

    @Test
    fun extractedCodeIsNotAMiss() {
        val summary = summarizeMisses(listOf(smsOk("淘宝", "123456")))
        assertEquals(0, summary.total)
        assertFalse(summary.hasMiss)
    }

    @Test
    fun plainMissCountsButIsNotImageMiss() {
        val summary = summarizeMisses(listOf(smsMiss("未识别 · 尾号1234")))
        assertEquals(1, summary.total)
        assertEquals(0, summary.imageMiss)
    }

    @Test
    fun imageMissCountsInBoth() {
        val summary = summarizeMisses(
            listOf(smsMiss("${EventLogRepository.IMAGE_MISS_PREFIX} · QQ邮箱")),
        )
        assertEquals(1, summary.total)
        assertEquals(1, summary.imageMiss)
    }

    @Test
    fun mixedHistoryAddsUp() {
        val entries = listOf(
            smsMiss("未识别 · 尾号1234"),
            smsMiss("${EventLogRepository.IMAGE_MISS_PREFIX} · QQ邮箱 · 招商银行"),
            smsOk("淘宝", "888888"),
            smsMiss("${EventLogRepository.IMAGE_MISS_PREFIX} · QQ邮箱"),
        )
        val summary = summarizeMisses(entries)
        assertEquals(3, summary.total)
        assertEquals(2, summary.imageMiss)
        assertTrue(summary.hasMiss)
    }

    @Test
    fun otherKindsAreIgnored() {
        val entries = listOf(
            EventEntry(at = 1L, kind = EventKind.NoMatch, detail = "未识别 · 某App"),
            EventEntry(at = 1L, kind = EventKind.Matched, detail = "命中"),
            EventEntry(at = 1L, kind = EventKind.LaunchFailed, detail = "启动失败"),
        )
        val summary = summarizeMisses(entries)
        assertEquals(0, summary.total)
    }

    @Test
    fun isCodeMissMatchesWhatTheFilterUses() {
        assertTrue(smsMiss("未识别 · 尾号1234").isCodeMiss())
        assertTrue(smsMiss("${EventLogRepository.IMAGE_MISS_PREFIX} · QQ邮箱").isCodeMiss())
        assertFalse(smsOk("淘宝", "123456").isCodeMiss())
        assertFalse(EventEntry(at = 1L, kind = EventKind.NoMatch, detail = "未命中").isCodeMiss())
    }

    @Test
    fun isImageMissOnlyForImagePrefix() {
        assertTrue(smsMiss("${EventLogRepository.IMAGE_MISS_PREFIX} · QQ邮箱 · 招商银行").isImageMiss())
        // 普通未识别不是图片码，虽然它也是「错过」
        assertFalse(smsMiss("未识别 · 尾号1234").isImageMiss())
        assertFalse(smsOk("淘宝", "123456").isImageMiss())
    }

    @Test
    fun filterKeepsOnlyMissedEntries() {
        val entries = listOf(
            smsMiss("未识别 · 尾号1234"),
            smsOk("淘宝", "888888"),
            smsMiss("${EventLogRepository.IMAGE_MISS_PREFIX} · QQ邮箱"),
            EventEntry(at = 1L, kind = EventKind.Matched, detail = "命中"),
        )
        assertEquals(listOf(0, 2), entries.withIndex().filter { it.value.isCodeMiss() }.map { it.index })
    }
}