package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 源码里不许留用不到的 import。
 *
 * Kotlin 编译器不会因为「导进来没用」报错，编辑器里变灰的提示也没人天天盯着看，于是这种东西能
 * 一路躺好几个版本：删掉某个 `Spacer` 之后 `sp` 的导入还在，抽走某个 Compose 包装之后
 * `Composable` 的导入还在。它们不影响行为，但会让「这个符号到底谁在用」变模糊。
 *
 * 判断方式：取 import 的最后一段符号名，在整份文件里按词边界数一遍，只出现一次（就是 import
 * 那一行）就算没用。属性委托的 `getValue`/`setValue` 是隐式调用，按约定放行。
 */
class UnusedImportTest {

    private val implicitSymbols = setOf("getValue", "setValue", "provideDelegate")

    @Test
    fun `源码里没有用不到的 import`() {
        val root = File("src/main/java")
        if (!root.exists()) return

        val offenders = mutableListOf<String>()
        root.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .forEach { file ->
                val text = file.readText()
                for (line in text.lineSequence()) {
                    val match = Regex("^import ([\\w.]+)$").find(line.trim()) ?: continue
                    val symbol = match.groupValues[1].substringAfterLast('.')
                    if (symbol == "*" || symbol in implicitSymbols) continue
                    val uses = Regex("\\b${Regex.escape(symbol)}\\b").findAll(text).count()
                    if (uses <= 1) offenders += "${file.path}: $symbol"
                }
            }

        assertTrue(
            "这些 import 在文件里没有第二处引用，删掉：\n" + offenders.joinToString("\n"),
            offenders.isEmpty(),
        )
    }
}
