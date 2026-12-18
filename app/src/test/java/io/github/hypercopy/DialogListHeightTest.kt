package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 弹窗里的列表高度只认 [DialogListMaxHeight]，不许就地写死。
 *
 * 同一个「选分组」「选应用」「选 Activity」的列表，之前有一处写的是 `heightIn(max = 260.dp)`，
 * 另外四处走的都是 `DialogListMaxHeight`(320dp)。差这 60dp 的后果是同一件事在两个弹窗里能看的
 * 条数不一样，而且那个 260 谁也不知道为什么是这个数——改 `AppDimens` 也不会跟着变。
 *
 * 分类胶囊同理：移动分组弹窗以前手搓了一版「主色底 + 6dp 竖距」的胶囊，高度 30dp，
 * 而全 App 唯一的胶囊组件 `CategoryChip` 是 32dp、中性底。两套语言并存时，用户看到的是
 * 「同一个东西在两个页面颜色/高度都不同」，改一处也不会同步到另一处。
 */
class DialogListHeightTest {

    @Test
    fun `弹窗里的列表高度不写裸 dp`() {
        val root = File("src/main/java")
        if (!root.exists()) return

        val bareHeight = mutableListOf<String>()
        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val text = file.readText()
                Regex("""heightIn\(\s*max\s*=\s*[0-9]""").findAll(text).forEach {
                    bareHeight += "${file.path}: ${it.value}"
                }
            }

        assertTrue(
            "弹窗列表的高度要走 DialogListMaxHeight，别就地写死：\n" + bareHeight.joinToString("\n"),
            bareHeight.isEmpty(),
        )
    }

    @Test
    fun `移动分组弹窗的分类胶囊用 CategoryChip`() {
        val file = File("src/main/java/io/github/hypercopy/ui/pages/rules/RulesDialogs.kt")
        if (!file.exists()) return
        val text = file.readText()

        val moveDialog = text
            .substringAfter("internal fun RuleMoveGroupDialog(")
            .substringBefore("internal fun RuleImportDialog(")

        assertTrue(
            "移动分组弹窗的分类胶囊要复用 CategoryChip，不要就地再拼一套胶囊",
            moveDialog.contains("CategoryChip("),
        )
        assertTrue(
            "移动分组弹窗不该再出现自绘胶囊的痕迹（ChipCornerRadius / 竖距 6dp）",
            !moveDialog.contains("ChipCornerRadius") && !moveDialog.contains("vertical = 6.dp"),
        )
        assertTrue(
            "移动分组弹窗的列表高度要走 DialogListMaxHeight",
            moveDialog.contains("heightIn(max = DialogListMaxHeight)"),
        )
    }
}
