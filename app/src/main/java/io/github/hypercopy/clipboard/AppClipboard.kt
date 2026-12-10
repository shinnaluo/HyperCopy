package io.github.hypercopy.clipboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import io.github.hypercopy.Config

/**
 * App 侧剪贴板读写统一入口。
 *
 * 之前「清空剪贴板」在三个文件里各写了一遍，写文本时 ClipData 的 label 还有空串、
 * `"HyperCopy"`、`"hypercopy:sms-code"` 三种写法——label 不是随便的备注，hook 侧靠它
 * 判断这次复制是不是验证码，所以必须集中定义。
 */
object AppClipboard {

    /** 清空剪贴板（跳转后清理）。label 用固定常量，避免被当成一次用户复制记录。 */
    fun clear(context: Context) {
        runCatching {
            manager(context).setPrimaryClip(ClipData.newPlainText(Config.CLIP_LABEL_CLEAR, ""))
        }
    }

    /** 普通文本复制。返回 false 表示系统拒绝了这次写入。 */
    fun copy(context: Context, text: String, label: String = Config.CLIP_LABEL_TEXT): Boolean {
        return runCatching {
            manager(context).setPrimaryClip(ClipData.newPlainText(label, text))
            true
        }.getOrDefault(false)
    }

    private fun manager(context: Context): ClipboardManager {
        return context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }
}