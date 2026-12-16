package io.github.hypercopy.data.rules

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 从一整段分享文本里摘出链接的回归用例。
 *
 * 这些文本都是从真实剪贴板抄下来的形制：链接后面**不留空格**就接商品名、提取码、中文标点。
 * 之前用 `[^\s]*` 收路径，中文会被一起吞进链接，跳过去就是打不开的地址。
 */
class RuleInputUrlTest {

    @Test
    fun stopsBeforeChineseProductName() {
        assertEquals(
            "https://m.tb.cn/h.5Xk9",
            extractFirstInputUrl("【淘宝】https://m.tb.cn/h.5Xk9 「好物推荐」点击链接直接打开"),
        )
    }

    @Test
    fun keepsTrailingSlashOfDouyinShortLink() {
        assertEquals(
            "https://v.douyin.com/iR8kLmN/",
            extractFirstInputUrl("7.94 复制打开抖音，看看【作品】 https://v.douyin.com/iR8kLmN/ 复制此链接"),
        )
    }

    @Test
    fun stopsBeforeAccessCode() {
        assertEquals(
            "https://pan.baidu.com/s/1abcDEF",
            extractFirstInputUrl("https://pan.baidu.com/s/1abcDEF提取码：ab12"),
        )
    }

    @Test
    fun stripsFullWidthBrackets() {
        assertEquals("https://e.cn/AbCdEf", extractFirstInputUrl("（https://e.cn/AbCdEf）"))
    }

    @Test
    fun keepsQueryParameters() {
        assertEquals(
            "https://m.tb.cn/h.5Xk9?tk=AbCd123&sm=1a2b3c",
            extractFirstInputUrl("https://m.tb.cn/h.5Xk9?tk=AbCd123&sm=1a2b3c"),
        )
    }

    @Test
    fun stopsAtChineseComma() {
        assertEquals(
            "https://www.bilibili.com/video/BV1xx411c7mD",
            extractFirstInputUrl("看这个https://www.bilibili.com/video/BV1xx411c7mD，很好看"),
        )
    }

    @Test
    fun addsSchemeWhenMissing() {
        assertEquals("https://e.cn/AbCdEf", normalizeInputUrl("e.cn/AbCdEf"))
        assertEquals("magnet:?xt=urn:btih:abc", normalizeInputUrl("magnet:?xt=urn:btih:abc"))
    }

    @Test
    fun stripsTrackingParamsOnly() {
        assertEquals(
            "https://e.cn/AbCdEf?tk=abc",
            stripTrackingParams("https://e.cn/AbCdEf?utm_source=wx&tk=abc&spm=1.2"),
        )
        // 业务参数一个都不能动，否则链接直接打不开
        assertEquals(
            "https://pan.baidu.com/s/1abc?pwd=ab12",
            stripTrackingParams("https://pan.baidu.com/s/1abc?pwd=ab12"),
        )
    }
}