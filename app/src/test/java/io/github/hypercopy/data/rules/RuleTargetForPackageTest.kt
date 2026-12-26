package io.github.hypercopy.data.rules

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 换目标 App 时「钉住的界面」怎么办。
 *
 * `component` 是 `包名/类名`。规则原来钉着 115 的云下载页，用户把目标换成夸克之后
 * 若还留着 `com.115.pan/...`，`launchIntentFor` 是「有组件就按组件起、不再 setPackage」，
 * 于是换完应用点下去还是打开 115 —— 列表上却已经写着夸克。
 *
 * 编辑页里选包名一直是这个口径（选到的包名和原来不同就清掉类名），
 * 批量换应用 / 补候选应用以前没跟上，这里把这三种情形钉住。
 */
class RuleTargetForPackageTest {

    private fun target(packageName: String, component: String = "") = RuleTarget(
        type = RuleTargetType.Url,
        template = "https://115.com/s/\$input",
        packageName = packageName,
        component = component,
    )

    @Test
    fun clearsPinnedComponentOfTheOldApp() {
        val next = target("com.115.pan", "com.115.pan/com.115.pan.download.CloudDownloadActivity")
            .forPackage("com.quark.browser")
        assertEquals("com.quark.browser", next.packageName)
        assertEquals("旧 App 的页面必须清掉，否则起不来新 App", "", next.component)
    }

    @Test
    fun keepsComponentWhenItBelongsToTheNewPackage() {
        // 同一个 App 内部换页面（或重复点同一个包名）不该把类名抹掉
        val pinned = "com.115.pan/com.115.pan.download.CloudDownloadActivity"
        val next = target("com.115.pan", pinned).forPackage("com.115.pan")
        assertEquals(pinned, next.component)
    }

    @Test
    fun keepsBlankComponentBlank() {
        val next = target("com.taobao.taobao").forPackage("com.jingdong.app.mall")
        assertEquals("com.jingdong.app.mall", next.packageName)
        assertEquals("", next.component)
    }

    @Test
    fun keepsEverythingElseOfTheTarget() {
        val next = target("com.115.pan", "com.115.pan/com.115.pan.Main")
            .forPackage("com.quark.browser")
        assertEquals(RuleTargetType.Url, next.type)
        assertEquals("https://115.com/s/\$input", next.template)
        assertEquals(Intent.ACTION_VIEW, next.action)
    }

    @Test
    fun samePackageIsANoOp() {
        val original = target("com.taobao.taobao")
        assertEquals(original, original.forPackage("com.taobao.taobao"))
    }

    @Test
    fun fitsPackageOnlyWhenPrefixMatches() {
        assertTrue(target("com.115.pan", "com.115.pan/com.115.pan.Main").componentFitsPackage())
        assertTrue(
            "没有组件不算「钉在包里」，调用方要能据此跳过",
            !target("com.115.pan").componentFitsPackage(),
        )
        assertTrue(
            "组件属于别的 App 时不算",
            !target("com.quark.browser", "com.115.pan/com.115.pan.Main").componentFitsPackage(),
        )
        assertTrue(
            "包名为空时任何组件都不算数",
            !target("", "com.115.pan/com.115.pan.Main").componentFitsPackage(),
        )
    }

    @Test
    fun parsesRulesPackagesWithTheComponentPrunedAtTheSingleEntry() {
        // JSON 解析在 JVM 单测里跑不起来（org.json 是空实现），所以钉住接线：
        // 所有规则（规则包 / 备份 / 云端 / 磁盘）都从 ruleTargetFromJson 进内存，
        // 在这里清一次，导入、导出、体检就不必各修一遍
        val source = File("src/main/java/io/github/hypercopy/data/rules/RuleConfig.kt")
        assertTrue("找不到 RuleConfig.kt", source.exists())
        val text = source.readText()
        val body = text.substringAfter("fun ruleTargetFromJson(").substringBefore("fun RuleTarget.forPackage(")
        assertTrue("解析时没清掉不属于目标包的组件", body.contains("componentFitsPackage()"))
        assertTrue(
            "解析后要把不合适的组件真的摘掉，而不是只算一下",
            body.contains("target.copy(component = \"\")"),
        )
    }

    @Test
    fun repositoryUsesTheSameRuleOnBothBulkPaths() {
        // 批量换应用 / 补候选应用都必须走 forPackage，别再各自 copy(packageName = ...)
        val source = File("src/main/java/io/github/hypercopy/data/rules/RuleRepository.kt")
        assertTrue("找不到 RuleRepository.kt", source.exists())
        val text = source.readText()
        assertTrue("批量换应用没走 forPackage", text.contains("rule.target.forPackage(packageName)"))
        assertTrue("补候选应用没走 forPackage", text.contains("source.target.forPackage(packageName)"))
        assertTrue(
            "还有地方直接 copy(packageName = ...)，会留下旧 App 的组件",
            !text.contains("target.copy(packageName ="),
        )
    }
}
