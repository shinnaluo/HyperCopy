package io.github.hypercopy.clipboard

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog

/**
 * App 侧剪贴板读写统一入口。
 *
 * 之前「清空剪贴板」在三个文件里各写了一遍，写文本时 ClipData 的 label 还有空串、
 * `"HyperCopy"`、`"hypercopy:sms-code"` 三种写法——label 不是随便的备注，hook 侧靠它
 * 判断这次复制是不是验证码，所以必须集中定义。
 *
 * 写剪辑板这件事**后台调用不会抛异常、也不保证真写进去**，所以对外只暴露
 * [copyVerified]：写完读回比对，对上了才返回 true。之前跳转历史和诊断页直接用
 * 不校验的版本，写失败照样弹「已复制」，是同一个坑。
 */
object AppClipboard {
    private const val TAG = "HyperCopy"

    /** 清空剪贴板（跳转后清理）。label 用固定常量，避免被当成一次用户复制记录。 */
    fun clear(context: Context) {
        runCatching {
            manager(context).setPrimaryClip(ClipData.newPlainText(Config.CLIP_LABEL_CLEAR, ""))
        }
    }

    /**
     * 复制文本并读回校验。
     *
     * @param sensitive 验证码这类内容传 true：系统剪贴板浮层遇到敏感标记不再展示正文，
     * 少一道把内容摊在锁屏和横幅上的风险。
     * @return 读回来确实是这段文字才算成功。
     */
    fun copyVerified(
        context: Context,
        text: String,
        label: String = Config.CLIP_LABEL_TEXT,
        sensitive: Boolean = false,
    ): Boolean {
        if (text.isEmpty()) return false
        write(context, text, label, sensitive)
        return read(context) == text
    }

    /** 只写不校验，给「先自己写、失败再让 system_server 补写」那条链路用。 */
    fun write(
        context: Context,
        text: String,
        label: String = Config.CLIP_LABEL_TEXT,
        sensitive: Boolean = false,
    ) {
        runCatching {
            val clip = ClipData.newPlainText(label, text)
            if (sensitive) {
                runCatching {
                    clip.description.extras = PersistableBundle().apply { putBoolean(KEY_IS_SENSITIVE, true) }
                }
            }
            manager(context).setPrimaryClip(clip)
        }.onFailure { HyperLog.d(TAG, "clipboard write failed", it) }
    }

    /** 读回剪贴板当前文本，用来验证刚写进去的内容真的在。 */
    fun read(context: Context): String? {
        return runCatching {
            val clip = manager(context).primaryClip
            if (clip == null || clip.itemCount == 0) {
                null
            } else {
                clip.getItemAt(0).coerceToText(context.applicationContext)?.toString()
            }
        }.onFailure { HyperLog.d(TAG, "clipboard read failed", it) }.getOrNull()
    }

    private fun manager(context: Context): ClipboardManager {
        return context.applicationContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    }

    /** 与 ClipDescription.EXTRA_IS_SENSITIVE 取值一致。 */
    private const val KEY_IS_SENSITIVE = "android.extra.IS_SENSITIVE"
}