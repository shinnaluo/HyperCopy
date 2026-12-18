package io.github.hypercopy.clipboard.handling

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 透明 Activity 是 `singleTask`，连着复制两次时第二次会走 onNewIntent 而不是 onCreate。
 *
 * 以前没重写 onNewIntent：第二次复制的 token 永远不被消费，文本静默丢掉，
 * 已 `handled` 的实例再拿到焦点也会被自己的防重入挡回去——什么都没发生，日志也没有。
 * 这条守两件事：确实重写了 onNewIntent、并且真的把新 Intent 换上去（不 setIntent 就还在读旧的那份）。
 */
class ClipboardFloatingReuseTest {

    private val file = File("src/main/java/io/github/hypercopy/clipboard/handling/ClipboardFloatingActivity.kt")

    @Test
    fun `复用实例时要接住新的 Intent`() {
        if (!file.exists()) return
        val source = file.readText()
        assertTrue(
            "singleTask 的透明 Activity 必须重写 onNewIntent，否则第二次复制没人接",
            source.contains("override fun onNewIntent(intent: Intent)"),
        )
        assertTrue(
            "onNewIntent 里必须 setIntent(intent)，否则后面读 action/token 拿到的还是第一次那份",
            source.contains("setIntent(intent)"),
        )
        assertTrue(
            "换了 Intent 就要清掉防重入标记，不然新那条会被 handled 挡回去",
            source.contains("handled = false"),
        )
    }
}
