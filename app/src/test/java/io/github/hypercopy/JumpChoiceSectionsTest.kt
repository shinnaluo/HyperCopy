package io.github.hypercopy

import io.github.hypercopy.clipboard.jump.PendingJumpCoordinator
import io.github.hypercopy.ui.pages.jump.splitJumpChoices
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 候选页的两段：命中规则那段（按优先级）和同一个 App 的其它用户那段。
 *
 * 以前两段混在一张卡里，卡头写着「这次复制命中的规则，按优先级排列」，分身行既不是规则
 * 也没有优先级，属于卡头说错了。切开之后卡头的说法对每张卡都成立，这里守三件事：
 * 切分按 userId 走、顺序原样保留、两段合起来不丢不重。
 */
class JumpChoiceSectionsTest {

    private fun rule(index: Int, pkg: String, title: String = "") = PendingJumpCoordinator.JumpChoiceInfo(
        index = index,
        title = title,
        appLabel = pkg,
        packageName = pkg,
    )

    private fun user(userId: Int, name: String, pkg: String = "com.example") =
        PendingJumpCoordinator.JumpChoiceInfo(
            index = 0,
            title = name,
            appLabel = pkg,
            packageName = pkg,
            userId = userId,
        )

    @Test
    fun `只有命中规则时用户段为空`() {
        val sections = splitJumpChoices(listOf(rule(0, "com.a"), rule(1, "com.b")))
        assertEquals(listOf("com.a", "com.b"), sections.rules.map { it.packageName })
        assertTrue(sections.users.isEmpty())
    }

    @Test
    fun `分身行进用户段、规则段只留命中规则且各自顺序原样`() {
        val choices = listOf(
            rule(0, "com.a", "网盘"),
            rule(1, "com.b", "云取"),
            user(0, "主用户"),
            user(999, "工作空间（user 999）"),
        )
        val sections = splitJumpChoices(choices)
        assertEquals(listOf(0, 1), sections.rules.map { it.index })
        assertEquals(listOf("网盘", "云取"), sections.rules.map { it.title })
        assertEquals(listOf(0, 999), sections.users.map { it.userId })
        assertEquals(listOf("主用户", "工作空间（user 999）"), sections.users.map { it.title })
    }

    @Test
    fun `两段合起来不丢不重`() {
        val choices = listOf(rule(0, "com.a"), user(999, "分身"), rule(1, "com.b"), user(0, "主用户"))
        val sections = splitJumpChoices(choices)
        assertEquals(choices.size, sections.rules.size + sections.users.size)
        assertEquals(
            choices.map { it.packageName to it.userId }.sortedBy { it.second ?: -1 },
            (sections.rules + sections.users).map { it.packageName to it.userId }.sortedBy { it.second ?: -1 },
        )
    }

    @Test
    fun `页面按段分别出卡，卡头不再把分身行说成命中规则`() {
        val source = readSource("src/main/java/io/github/hypercopy/ui/pages/jump/JumpChoicePage.kt")
        assertTrue("页面应调用 splitJumpChoices 分段", source.contains("splitJumpChoices(choices)"))
        assertTrue("用户段要有自己的卡头", source.contains("R.string.jump_choice_users_header"))
        assertEquals(
            "两段各一张卡：规则段 + 用户段（首页空态不在其中）",
            2,
            Regex("""\bCard \{""").findAll(source).count(),
        )
        // 人群段那次 Card 必须包在 users.isNotEmpty() 的判断里，空段不能留一张空卡
        val usersBlock = source.substringAfter("if (sections.users.isNotEmpty())").substringBefore("item { GroupHeader(text = stringResource(hintRes)) }")
        assertTrue("用户段的卡必须在这里面", usersBlock.contains("Card {"))
    }

    /**
     * 页尾那句指路是给这一页当导航用的，说错地方比不说更糟。
     *
     * 以前只有一句「想固定用哪个，去规则里调优先级」：写的是应用那条路，可这一页补出分身行
     * 之后还有「用哪个用户」这件事，而它固定在设置里的「双开用户」，规则里根本没有这一项。
     */
    @Test
    fun `页尾指路按这一页实际有什么分开说`() {
        val source = readSource("src/main/java/io/github/hypercopy/ui/pages/jump/JumpChoicePage.kt")
        assertTrue("没有分身行时不提用户", source.contains("R.string.jump_choice_hint\n"))
        assertTrue("有分身行时换成带用户的那句", source.contains("R.string.jump_choice_hint_users"))
        assertTrue(
            "页尾那行要用上面选出来的键",
            source.contains("item { GroupHeader(text = stringResource(hintRes)) }"),
        )
        val zh = strings("values")
        val en = strings("values-en")
        assertTrue("两种语言都要有带用户的那句", zh.containsKey("jump_choice_hint_users") && en.containsKey("jump_choice_hint_users"))
        // 指路必须指向真的存在的那一项设置名，改设置名忘了改提示就会被这里拦下
        assertTrue(
            "中文提示要写对设置项名「${zh["cloned_app_user"]}」",
            zh["jump_choice_hint_users"].orEmpty().contains(zh["cloned_app_user"].orEmpty()),
        )
        assertTrue(
            "英文提示要写对设置项名「${en["cloned_app_user"]}」",
            en["jump_choice_hint_users"].orEmpty().contains(en["cloned_app_user"].orEmpty()),
        )
        assertTrue(
            "不带用户的那句不能提用户，它出现的场合没有用户行",
            !zh["jump_choice_hint"].orEmpty().contains("用户"),
        )
    }

    private fun strings(dir: String): Map<String, String> = readSource("src/main/res/$dir/strings.xml").let { xml ->
        Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
            .findAll(xml)
            .associate { it.groupValues[1] to it.groupValues[2] }
    }

    private fun readSource(path: String): String =
        java.io.File(path).let { file ->
            if (file.exists()) file.readText() else java.io.File("../$path").readText()
        }
}
