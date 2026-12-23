package io.github.hypercopy.ui.pages.rules

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 分组配置的落盘必须在 IO 上做。
 *
 * `RuleGroupRepository.persist` 是整份 JSON 的原子重写（写临时文件 + fsync + 改名），
 * 而分组管理弹窗的改名、上下挪位、删组，以及「新建分组并移动规则」全都挂在点击回调上——
 * 直接在回调里写就是主线程上一次白给的卡帧。同一份文件的读取早就挪进了 `withContext(Dispatchers.IO)`，
 * 写入这条路以前漏了。
 */
class GroupConfigWriteOffMainThreadTest {

    private fun sourceOf(path: String): String =
        File("src/main/java/io/github/hypercopy/$path")
            .readText()
            .replace(Regex("""/\*.*?\*/"""), "")
            .replace(Regex("""//[^\n]*"""), "")

    /** 从 marker 所在的第一个 `{` 开始做花括号配平，取出那一段。 */
    private fun block(source: String, marker: String): String {
        val start = source.indexOf(marker)
        assertTrue("找不到 $marker", start >= 0)
        val open = source.indexOf('{', start)
        var depth = 0
        for (index in open until source.length) {
            when (source[index]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(open, index + 1)
                }
            }
        }
        throw AssertionError("$marker 的花括号没闭合")
    }

    @Test
    fun 分组改名挪位删组都在IO块里落盘() {
        val source = sourceOf("ui/pages/rules/RuleClearDialogs.kt")
        listOf(
            "withContext(Dispatchers.IO) { groupRepository.rename(groupId, name) }",
            "withContext(Dispatchers.IO) { groupRepository.move(groupId, delta) }",
            "withContext(Dispatchers.IO) { groupRepository.delete(groupId) }",
        ).forEach { assertTrue("缺少 IO 包裹：$it", source.contains(it)) }
        // 旧写法把写盘和判断写在同一句里，等于在点击回调（主线程）上写盘
        assertFalse(source.contains("if (groupRepository.rename("))
        assertFalse(source.contains("if (groupRepository.move("))
        assertFalse(source.contains("if (groupRepository.delete("))
    }

    @Test
    fun 新建分组的分组落盘在mutate块里() {
        val body = block(sourceOf("ui/pages/rules/RulesPageDialogHosts.kt"), "onCreateGroupAndMove = {")
        val mutate = body.indexOf("mutator.mutateFor(")
        val blockStart = body.indexOf("block = {")
        val persist = body.indexOf("groupRepository.persist(updated)")
        assertTrue("persist 没被搬走", persist >= 0)
        assertTrue("persist 仍在 mutate 之前，等于还在主线程上写盘", persist > mutate)
        assertTrue("persist 不在 IO 的 block 里", persist > blockStart)
    }
}
