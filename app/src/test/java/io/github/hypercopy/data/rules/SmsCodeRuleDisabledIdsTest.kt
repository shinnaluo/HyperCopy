package io.github.hypercopy.data.rules

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 验证码规则开关：拨完之后「停用的内置 id」这张表该长什么样。
 *
 * 开关这条路上真正的分支只有这一处，其余都是落盘；把它抽成纯函数是为了能在这里
 * 把三种情况钉住：关掉要加进去、打开要移除、别把别人的 id 一起动了。
 */
class SmsCodeRuleDisabledIdsTest {

    @Test
    fun 关掉一条内置规则就把它记进停用表() {
        assertEquals(setOf("builtin_a"), updatedDisabledIds(emptySet(), "builtin_a", enabled = false))
    }

    @Test
    fun 打开一条已停用的规则就把它从停用表里摘掉() {
        assertEquals(emptySet<String>(), updatedDisabledIds(setOf("builtin_a"), "builtin_a", enabled = true))
    }

    @Test
    fun 打开一条本来就没停用的规则不动整张表() {
        val current = setOf("builtin_b")
        assertEquals(current, updatedDisabledIds(current, "builtin_a", enabled = true))
    }

    @Test
    fun 关掉再打开回到原来的表() {
        val current = setOf("builtin_b")
        val off = updatedDisabledIds(current, "builtin_a", enabled = false)
        assertEquals(setOf("builtin_b", "builtin_a"), off)
        assertEquals(current, updatedDisabledIds(off, "builtin_a", enabled = true))
    }

    @Test
    fun 只动这一条别的id原样保留() {
        val current = setOf("builtin_b", "builtin_c")
        assertEquals(
            setOf("builtin_b", "builtin_c", "builtin_a"),
            updatedDisabledIds(current, "builtin_a", enabled = false),
        )
    }

    /**
     * 落盘结果必须传到界面：这两条写路径都不抛异常，`runCatching{…}.isSuccess` 恒为真，
     * 「写失败就把开关拨回去」那段以前是死代码。
     */
    @Test
    fun 开关结果按落盘返回值判而不是按有没有抛异常() {
        val repository = read("src/main/java/io/github/hypercopy/data/rules/SmsCodeRuleRepository.kt")
        assertTrue(
            "setEnabled 必须返回落盘结果",
            repository.contains("fun setEnabled(ruleId: String, enabled: Boolean): Boolean"),
        )
        assertTrue(
            "自定义规则那次落盘的结果不能丢",
            repository.contains("val customSaved = saveCustom("),
        )
        assertTrue(
            "两次落盘都成功才算成功",
            repository.contains("return disabledSaved && customSaved"),
        )

        val section = read("src/main/java/io/github/hypercopy/ui/pages/smscode/SmsCodeRulesSection.kt")
        assertFalse("界面不能再用 isSuccess 判成功", section.contains(".isSuccess"))
        assertTrue("界面要取 setEnabled 的返回值", section.contains("repository.setEnabled(rule.id, enabled)"))
    }

    private fun read(path: String): String =
        File(path)
            .readText()
            .replace(Regex("""/\*.*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")
}
