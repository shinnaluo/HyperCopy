package io.github.hypercopy.ui.pages.rules

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 云规则页首屏顺序的源码守卫。
 *
 * 本地簿记（规则库 + 已下载 id / hash / 短信包）以前在列表上屏之后才补，首帧整屏写着「下载」，
 * 过一会儿齐刷刷跳成「已安装」，既像卡顿，也容易让人以为没装上又点一遍。
 * 这里钉住「先并行取、等齐再上屏」的顺序，改动顺序时测试会先红。
 */
class CloudLoadOrderTest {

    private fun source(): String? {
        val file = File("src/main/java/io/github/hypercopy/ui/pages/rules/CloudRulesPage.kt")
        return if (file.exists()) file.readText() else null
    }

    @Test
    fun `install snapshot and cloud list are awaited before the list is shown`() {
        val text = source() ?: return
        val start = text.indexOf("val installJob = launch { refreshDownloadedIds() }")
        val join = text.indexOf("installJob.join()")
        // 只认网络分支里那处赋值：缓存分支的 `cloudRules = it` 本来就在更前面
        val show = text.indexOf("cloudRules = it\n                    if (showSuccessToast)")
        assertTrue("没找到并行取簿记的启动点", start >= 0)
        assertTrue("簿记必须等回来再上屏", join > start)
        assertTrue("簿记回来之后才允许把列表交给界面", show > join)
    }

    @Test
    fun `list is not published before the install snapshot is refreshed`() {
        val text = source() ?: return
        // 旧写法：先 loading=false，再在末尾补 refreshDownloadedIds()
        val legacy = "loading = false\n            refreshDownloadedIds()"
        assertTrue("簿记刷新被挪回列表上屏之后了", !text.contains(legacy))
    }
}
