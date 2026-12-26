package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 分身用户的文案只能有一种写法。
 *
 * 同一个「用户 5」在中文界面上曾经有四种样子：设置页下拉「工作资料（user 5）」、岛按钮
 * 「工作资料（5）」、诊断页「可以交给 user 5 打开」、无名时「用户 5」。更糟的是设置页下拉
 * 先取 fallback 再套 `%1$s（%2$d）`，空名用户直接显示成「用户 5（user 5）」——名字和 id 各两遍。
 * 规则页的用户菜单早改成「空名只写用户 5」，设置页那条路没跟上，于是同一个概念两处不同。
 */
class ClonedAppUserLabelTest {

    private fun source(path: String): String =
        File("src/main/java/io/github/hypercopy/$path").takeIf { it.exists() }?.readText().orEmpty()

    private fun strings(dir: String): Map<String, String> {
        val file = File("src/main/res/$dir/strings.xml").takeIf { it.exists() } ?: return emptyMap()
        return Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(file.readText())
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    private val zh = strings("values")
    private val en = strings("values-en")
    private val options = source("ui/pages/settings/SettingsOptions.kt")
    private val screen = source("ui/framework/AppScreen.kt")

    @Test
    fun `中文里分身文案与岛按钮完全一致`() {
        assertEquals(zh["action_jump_user_format"], zh["cloned_app_user_format"])
        assertEquals("%1\$s（%2\$d）", zh["cloned_app_user_format"])
    }

    @Test
    fun `中文界面不再出现裸 user 字样`() {
        assertFalse(zh["cloned_app_user_format"].orEmpty().contains("user"))
        assertFalse(zh["rule_test_system_ready"].orEmpty().contains("user"))
        // 英文那边照旧带 user，改中文时别把手一抖把英文也删了
        assertTrue(en["cloned_app_user_format"].orEmpty().contains("user"))
        assertTrue(en["rule_test_system_ready"].orEmpty().contains("user"))
    }

    @Test
    fun `空名只写用户 5不会再套一次格式`() {
        // 拼装只剩一份：ifBlank/空判断走 fallback，名字非空才走 format
        val blank = options.indexOf("user.name.isBlank()")
        val fallback = options.indexOf("R.string.cloned_app_user_fallback", blank)
        val format = options.indexOf("R.string.cloned_app_user_format", blank)
        assertTrue("缺少空名判断", blank >= 0)
        assertTrue("空名分支要先用 fallback", fallback > blank)
        assertTrue("format 只能在名字非空的分支里", format > fallback)
        assertFalse("设置页不该再自己拼 format", options.contains("ifBlank {"))
    }

    @Test
    fun `设置页与规则页共用同一份拼装`() {
        assertTrue(options.contains("fun clonedAppUserLabel(context: Context, user: AndroidUser)"))
        assertTrue(options.contains("ClonedAppUserOption(clonedAppUserLabel(context, user), user.id)"))
        assertTrue(screen.contains("text = clonedAppUserLabel(context, user),"))
        assertFalse("规则页那张菜单不该再直接取 format 文案", screen.contains("R.string.cloned_app_user_format"))
    }

    /**
     * 主用户不能按分身那套格式化。
     *
     * 规则页「系统链接用哪个用户」那张菜单直接把 `readUsers()` 全量铺开，而它一定含 id 0；
     * 走 format 就成了「机主（0）」，`pm list users` 没吐 0 号时名字为空，更会显示成「用户 0」。
     * 跳转侧（`userActionTitle`）和候选页对同一个用户叫「主用户」。
     */
    @Test
    fun `主用户单列一条不套分身格式`() {
        val zeroBranch = options.indexOf("user.id == 0 ->")
        val fallback = options.indexOf("R.string.cloned_app_user_fallback", zeroBranch)
        assertTrue("缺少主用户分支", zeroBranch >= 0)
        assertTrue("主用户要排在空名分支之前", fallback > zeroBranch)
        val branchEnd = options.indexOf("R.string.cloned_app_user_fallback", zeroBranch)
        assertTrue(
            "主用户分支要用 action_jump_main_user",
            options.substring(zeroBranch, branchEnd).contains("R.string.action_jump_main_user"),
        )
        assertEquals("主用户", zh["action_jump_main_user"])
        assertEquals("Main user", en["action_jump_main_user"])
    }

    /** 上面那条分支真的走得到：`readUsers()` 保证列表里一定有 0 号用户。 */
    @Test
    fun `用户列表一定带 0 号用户`() {
        val repository = source("data/systemlink/SystemLinkRepository.kt")
        assertTrue(repository.contains("listOf(AndroidUser(0, \"\")) + users"))
    }
}
