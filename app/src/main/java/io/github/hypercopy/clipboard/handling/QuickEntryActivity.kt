package io.github.hypercopy.clipboard.handling

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import io.github.hypercopy.R

/**
 * 系统菜单入口：文本选择菜单里的「HyperCopy」，以及分享面板里把文本发给 HyperCopy。
 *
 * 这是本项目**唯一不需要 hook** 的触发方式：`ACTION_PROCESS_TEXT` 与 `ACTION_SEND` 都是系统
 * 公开入口，不碰别人的进程、不改别人的界面，所以它在任何风控口径下都是安全的。
 *
 * 三条行为约定：
 *
 * 1. **不进 App 名单**。名单管的是被动监听，这里是用户点着要处理这一次，传 `userInitiated = true`；
 * 2. **不改用户的编辑器**。`ACTION_PROCESS_TEXT` 的返回值会替换选中文本，所以我们把原文原样
 *    返回（`RESULT_OK` + 同一段文字），等于什么都没改；
 * 3. **不占前台**。处理放到与广播同一条工作线程上，Activity 立刻结束——用透明主题，
 *    用户看到的是系统菜单收起、目标 App 起来，而不是中间闪一屏空白。
 */
class QuickEntryActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val action = intent?.action
        val text = readText(action)
        // PROCESS_TEXT 的返回会替换选区：原样还回去，用户的文字不变
        if (action == Intent.ACTION_PROCESS_TEXT) {
            setResult(RESULT_OK, Intent().putExtra(Intent.EXTRA_PROCESS_TEXT, text))
        }
        finish()
        if (text.isEmpty()) {
            Toast.makeText(applicationContext, R.string.quick_entry_empty, Toast.LENGTH_SHORT).show()
            return
        }
        val source = referrer?.host.orEmpty()
        // 0 延迟也要排队：规则匹配要读文件、编译正则、问 PackageManager，
        // 不能落在主线程上（和 ClipboardFloatingActivity 走同一条线程，两条路不会并发）
        ClipboardTextReceiver.postDelayed(0L) {
            ClipboardTextHandler.handle(applicationContext, text, source, userInitiated = true)
        }
    }

    private fun readText(action: String?): String {
        val extra = if (action == Intent.ACTION_PROCESS_TEXT) {
            Intent.EXTRA_PROCESS_TEXT
        } else {
            Intent.EXTRA_TEXT
        }
        return intent?.getCharSequenceExtra(extra)?.toString()?.trim().orEmpty()
    }
}
