package io.github.hypercopy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 剪贴板 label 的约定：自家写入必须以 [Config.CLIP_LABEL_SELF_PREFIX] 开头。
 *
 * hook 侧只按这个前缀判断「这次复制是不是本模块自己写的」，漏一个就会被当成用户复制，
 * 于是复制历史里的链接会立刻再命中同一条规则、又弹一次岛，规则命中次数也被自己刷高。
 */
class ClipLabelTest {

    @Test
    fun `默认文本标签带自家前缀`() {
        assertTrue(Config.CLIP_LABEL_TEXT.startsWith(Config.CLIP_LABEL_SELF_PREFIX))
    }

    @Test
    fun `验证码标签带自家前缀`() {
        assertTrue(Config.CLIP_LABEL_SMS_CODE.startsWith(Config.CLIP_LABEL_SELF_PREFIX))
    }

    @Test
    fun `清空剪贴板的空标签不冒充用户复制`() {
        // 空标签本身不带前缀，但写进去的正文是空串，hook 侧的长度检查会先把它丢掉
        assertFalse(Config.CLIP_LABEL_CLEAR.startsWith(Config.CLIP_LABEL_SELF_PREFIX))
    }
}