package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 弹窗底部的「取消 / 确认」两颗按钮，间隔只有一种。
 *
 * 这批弹窗是三拨写的：规则类的几处用 `Arrangement.spacedBy(SpacingSm)`，
 * 输入框弹窗和更新提示用 `Spacer(Modifier.width(20.dp))` 顶开。同样是两颗等宽按钮，
 * 一个间隙 8dp、一个 20dp，并排看就是两套界面。现在统一成 8dp，这里守住不再回退。
 */
class DialogButtonGapTest {

    private fun source(path: String): String? = File(path).takeIf { it.exists() }?.readText()

    @Test
    fun `界面层不再用裸间隔顶开弹窗按钮`() {
        val root = File("src/main/java/io/github/hypercopy/ui")
        if (!root.exists()) return
        val offenders = root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .filter { file ->
                val text = file.readText()
                text.contains("Spacer(Modifier.width(20.dp))") || text.contains("Spacer(modifier = Modifier.width(20.dp))")
            }
            .map { it.name }
            .toList()

        assertTrue("弹窗按钮间隔要走 Arrangement.spacedBy(SpacingSm)：$offenders", offenders.isEmpty())
    }

    @Test
    fun `输入框弹窗与更新提示的按钮行走统一间距`() {
        val dialog = source("src/main/java/io/github/hypercopy/ui/components/SmsCodeDialogs.kt") ?: return
        assertTrue(
            "取消 / 保存两颗按钮要 spacedBy(SpacingSm)",
            dialog.contains("horizontalArrangement = Arrangement.spacedBy(SpacingSm)"),
        )

        val screen = source("src/main/java/io/github/hypercopy/ui/framework/AppScreen.kt") ?: return
        assertFalse("更新提示不该再自己塞 Spacer 顶开按钮", screen.contains("Spacer(Modifier.width("))
        assertTrue(
            "更新提示的按钮行同样走 spacedBy(SpacingSm)",
            screen.contains("horizontalArrangement = Arrangement.spacedBy(SpacingSm)"),
        )
    }
}
