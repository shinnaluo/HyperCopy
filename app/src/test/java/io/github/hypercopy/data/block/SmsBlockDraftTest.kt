package io.github.hypercopy.data.block

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

/** 规则草稿：归一、校验、去重、增删。界面只负责调这些函数，所以正确性都压在这里。 */
class SmsBlockDraftTest {

    private val empty = SmsBlockConfig()

    @Test
    fun `号码归一去掉加号和空格`() {
        // `+86` 只在剩下 11 位手机号时才剥：短号前面挂 +86 的写法并不存在，
        // 剥了反而会把「8610690000」这种真号弄错
        assertEquals("13800138000", SmsBlockDraft.normalize(BlockTarget.Sender, "+86 138 0013 8000"))
        assertEquals("10690000", SmsBlockDraft.normalize(BlockTarget.Sender, "1069 0000"))
        assertEquals("1069", SmsBlockDraft.normalize(BlockTarget.Segment, "1069"))
    }

    @Test
    fun `正则只去首尾空白`() {
        assertEquals("^1069\\d+$", SmsBlockDraft.normalize(BlockTarget.SenderRegex, "  ^1069\\d+$  "))
    }

    @Test
    fun `空内容拒掉`() {
        assertEquals(BlockDraftError.Empty, SmsBlockDraft.validate(empty, BlockTarget.Segment, "   "))
    }

    @Test
    fun `号段混进字母拒掉而不是悄悄截成数字`() {
        assertEquals(BlockDraftError.NotDigits, SmsBlockDraft.validate(empty, BlockTarget.Segment, "1069abc"))
    }

    @Test
    fun `太短的号段拒掉`() {
        assertEquals(BlockDraftError.TooShort, SmsBlockDraft.validate(empty, BlockTarget.Segment, "10"))
    }

    @Test
    fun `坏正则拒掉`() {
        assertEquals(BlockDraftError.BadRegex, SmsBlockDraft.validate(empty, BlockTarget.ContentRegex, "退订("))
    }

    @Test
    fun `同类型同内容算重复`() {
        val config = SmsBlockDraft.addRule(empty, "block-1", BlockTarget.Segment, "1069", BlockAction.Skip)
        assertNotNull(config)
        assertEquals(
            BlockDraftError.Duplicate,
            SmsBlockDraft.validate(config!!, BlockTarget.Segment, "1069"),
        )
    }

    @Test
    fun `归一后一样的号码也算重复`() {
        val config = SmsBlockDraft.addRule(empty, "block-1", BlockTarget.Sender, "13800138000", BlockAction.Skip)
        assertEquals(
            BlockDraftError.Duplicate,
            SmsBlockDraft.validate(config!!, BlockTarget.Sender, "+86 138 0013 8000"),
        )
    }

    @Test
    fun `不同类型同内容可以共存`() {
        val config = SmsBlockDraft.addRule(empty, "block-1", BlockTarget.Segment, "1069", BlockAction.Skip)
        assertNull(SmsBlockDraft.validate(config!!, BlockTarget.ContentRegex, "1069"))
    }

    @Test
    fun `加规则存的是归一后的内容`() {
        val config = SmsBlockDraft.addRule(empty, "block-1", BlockTarget.Sender, "+86 138 0013 8000", BlockAction.Record)
        val rule = config!!.rules.single()
        assertEquals("13800138000", rule.pattern)
        assertEquals(BlockAction.Record, rule.action)
        assertEquals(BlockTarget.Sender, rule.target)
    }

    @Test
    fun `关规则和删规则都按 id 走`() {
        val config = SmsBlockDraft.addRule(empty, "block-1", BlockTarget.Segment, "1069", BlockAction.Skip)!!
        val disabled = SmsBlockDraft.setRuleEnabled(config, "block-1", false)
        assertEquals(false, disabled.rules.single().enabled)
        assertEquals(0, SmsBlockDraft.removeRule(disabled, "block-1").rules.size)
    }

    @Test
    fun `白名单归一后再存，重复的不再加`() {
        val config = SmsBlockDraft.addWhitelist(empty, "955 88")
        assertEquals(listOf("95588"), config!!.whitelist)
        assertNull(SmsBlockDraft.addWhitelist(config, "955 88"))
    }

    @Test
    fun `白名单拒掉字母和太短的号段`() {
        assertNull(SmsBlockDraft.addWhitelist(empty, "95abc588"))
        assertNull(SmsBlockDraft.addWhitelist(empty, "95"))
    }

    @Test
    fun `白名单可以按项删除`() {
        val config = SmsBlockDraft.addWhitelist(empty, "95588")!!
        assertEquals(0, SmsBlockDraft.removeWhitelist(config, "95588").whitelist.size)
    }
}
