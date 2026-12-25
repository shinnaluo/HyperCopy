package io.github.hypercopy.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 关键词两份清单的合并与拆分。
 *
 * 这几条盯着的是同一个事故：撤掉一个云端关键词包，把用户自己手敲的同名词一起删掉了。
 */
class SmsKeywordListsTest {

    @Test
    fun `combine 用户词在前，云端词追加在后`() {
        val merged = SmsKeywordLists.combine(listOf("验证码"), listOf("动态码", "校验码"))
        assertEquals(listOf("验证码", "动态码", "校验码"), merged)
    }

    @Test
    fun `combine 云端与用户重名时不重复`() {
        val merged = SmsKeywordLists.combine(listOf("验证码", "动态码"), listOf("动态码", "校验码"))
        assertEquals(listOf("验证码", "动态码", "校验码"), merged)
    }

    @Test
    fun `combine 两份都空时返回空`() {
        assertTrue(SmsKeywordLists.combine(emptyList(), emptyList()).isEmpty())
    }

    @Test
    fun `userPartOf 扣掉云端词，只留用户新增的`() {
        // 编辑框里看到的是合并结果：用户词「验证码」+ 云端词「动态码」，用户又加了「口令」
        val edited = listOf("验证码", "动态码", "口令")
        val userPart = SmsKeywordLists.userPartOf(edited, listOf("动态码"))
        assertEquals(listOf("验证码", "口令"), userPart)
    }

    @Test
    fun `userPartOf 用户删掉云端词时不会把它算成用户词`() {
        val userPart = SmsKeywordLists.userPartOf(listOf("验证码"), listOf("动态码"))
        assertEquals(listOf("验证码"), userPart)
    }

    @Test
    fun `userPartOf 云端为空时原样返回`() {
        val edited = listOf("验证码", "口令")
        assertEquals(edited, SmsKeywordLists.userPartOf(edited, emptyList()))
    }

    @Test
    fun `without 只删云端那份里的词，用户同名词不受影响`() {
        // 撤包：包里是「验证码」「动态码」，用户自己也填了「验证码」——只从云端那份里删
        val cloud = SmsKeywordLists.without(listOf("验证码", "动态码"), listOf("验证码"))
        assertEquals(listOf("动态码"), cloud)
        assertEquals(listOf("验证码"), SmsKeywordLists.userPartOf(listOf("验证码", "动态码"), listOf("动态码")))
    }

    @Test
    fun `without 保持原顺序且不影响未命中的词`() {
        val remain = SmsKeywordLists.without(listOf("a", "b", "c"), listOf("b", "zzz"))
        assertEquals(listOf("a", "c"), remain)
    }
}
