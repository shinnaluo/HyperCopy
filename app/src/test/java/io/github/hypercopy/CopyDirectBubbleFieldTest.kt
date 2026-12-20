package io.github.hypercopy

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 气泡换图标那一步的字段口径守卫。
 *
 * `BubbleView` 的四个子 View 混淆成 b/c/d/e，名字本身不带任何信息：
 * aicr 4.14.0 的 dexdump 里 `b` 是 ImageView（startIcon）、`c` 是 TextView（title）、
 * `d` 是 TextView（description）、`e` 是 ImageView（endIcon）。
 *
 * 一旦把 b 当 TextView、把 c 当 ImageView 取，`field()` 的 `type.isInstance` 会双双返回 null，
 * `fixIcon` 第一行就 return——编译不报、单测不报，真机上只表现为「图标一直是系统那个」。
 * 所以这里把口径钉死。
 */
class CopyDirectBubbleFieldTest {

    private val source: String = File(
        "src/main/java/io/github/hypercopy/hook/CopyDirectBubble.java",
    ).let { if (it.exists()) it.readText() else "" }

    /** 去掉注释再断言：注释里本来就会提到错误的写法。 */
    private val code: String = source
        .replace(Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL), "")
        .replace(Regex("""//[^\n]*"""), "")

    @Test
    fun `文案读 c，图标读 b`() {
        assertTrue(
            "title 在 c（TextView）上，读 b 会拿到 ImageView 被判空",
            code.contains("field(view, \"c\", TextView.class)"),
        )
        assertTrue(
            "startIcon 在 b（ImageView）上，读 c 会拿到 TextView 被判空",
            code.contains("field(view, \"b\", ImageView.class)"),
        )
    }

    @Test
    fun `不该再出现对调的取法`() {
        assertFalse("b 是 ImageView，不是文案", code.contains("field(view, \"b\", TextView.class)"))
        assertFalse("c 是 TextView，不是图标", code.contains("field(view, \"c\", ImageView.class)"))
    }
}
