package io.github.hypercopy.clipboard.handling

import android.app.Activity
import android.os.Bundle
import io.github.hypercopy.Config
import io.github.hypercopy.link.LinkInterceptPolicy
import io.github.hypercopy.link.LinkInterceptProbe

/**
 * 应用内点链接拦截的落点：hook 在 system_server 里把第三方 App 的 `ACTION_VIEW` 改道到这里，
 * 这里再把这条链接当成「刚刚复制的一段文本」交给同一条处理链路。
 *
 * 为什么绕这一圈而不是在 hook 里直接算出跳转：hook 只拿得到触发正则（粗筛用），
 * 拿不到规则的跳转参数、应用名单、候选排序这些。真正的判定必须回到 App 进程里跑，
 * 也就是 [ClipboardTextHandler.handle]——这样「点链接」和「复制链接」走的是同一套优先级，
 * 命中规则就直跳、命中不了就交给系统链接/浏览器兜底，用户不用学两套行为。
 *
 * 三条行为约定：
 *
 * 1. **透明、不占前台**：和 QuickEntryActivity 一样用透明主题，立刻 finish，
 *    用户看到的是「点了链接，目标 App 起来了」，而不是中间闪一屏；
 * 2. **算用户主动要处理这一次**：用户点了链接、并且是他自己把这个 App 加进拦截名单，
 *    所以传 `userInitiated = true`，不再被「App 名单」二次筛掉——名单管的是被动监听，
 *    在这里再拦一次只会变成「我点了它，它装没看见」；
 * 3. **来源是真实来源**：caller 包名照原样传下去，记录里能看出是哪条链接、从哪儿点的。
 *
 * 这个 Activity 是导出的（改道是换掉别人 startActivity 的 Intent，uid 仍是发起方，
 * 不导出会被系统按「调用方能否启动该组件」拒掉），所以入口处自己再卡一道：
 * 非 http/https、空串、超长的内容一律丢弃，不给外部留下「借它触发一次跳转」的口子。
 */
class LinkInterceptActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val url = intent?.getStringExtra(Config.EXTRA_LINK_INTERCEPT_URL).orEmpty().trim()
        val caller = intent?.getStringExtra(Config.EXTRA_LINK_INTERCEPT_CALLER).orEmpty()
        finish()
        if (!isAcceptable(url)) return
        // 走到这里说明 hook 已经改道成功了：记一行时间，诊断页据此区分「hook 没装」和「装上了但没命中」
        LinkInterceptProbe.record(applicationContext, caller, url)
        // 0 延迟也要排队：规则匹配要读文件、编译正则、问 PackageManager，不能落在主线程上
        ClipboardTextReceiver.postDelayed(0L) {
            ClipboardTextHandler.handle(applicationContext, url, caller, userInitiated = true)
        }
    }

    /** 和 hook 侧同一套口径：只处理 http/https、长度不超过剪贴板上限的链接。 */
    private fun isAcceptable(url: String): Boolean {
        if (url.isEmpty() || url.length > Config.CLIPBOARD_TEXT_MAX_LENGTH) return false
        val scheme = runCatching { android.net.Uri.parse(url).scheme }.getOrNull()
        return LinkInterceptPolicy.isWebScheme(scheme)
    }
}
