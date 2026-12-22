package io.github.hypercopy.data.mail

import android.content.Context
import io.github.hypercopy.HyperLog
import io.github.hypercopy.data.AtomicWrite
import org.json.JSONObject
import java.io.File

/**
 * 邮箱标题判据的存取。
 *
 * 词表以前是 `MailIntent` 里的三个 `private val`，改一个词要发版；现在落在
 * `filesDir/mail_hints.json`，可以用云端包覆盖、也可以在规则页里逐条删改。
 *
 * 读失败、文件不存在、三组词全空，一律退回 [MailHintRules.Default]：
 * 判据这套东西一旦空掉，邮箱验证码就直接哑了，宁可回到内置那份也不能返回空表。
 */
class MailHintStore(context: Context) {

    private val appContext = context.applicationContext
    private val file = File(appContext.filesDir, FILE_NAME)

    /**
     * 当前生效的词表。第一次读或改过之后走缓存，通知回调里每条都要用，不能每次读盘。
     *
     * 缓存挂在伴生对象上而不是实例上：这个类在进程里不止一个实例——通知监听服务常驻
     * 一个、规则页「邮箱提取」一档一个、整包备份再各 new 一个。实例级缓存意味着规则页
     * 改完词、监听那边照旧用自己那份，得等进程重启才生效，跟「下一条通知就用新词」正好相反。
     */
    fun current(): MailHintRules {
        CACHE?.let { return it }
        synchronized(CACHE_LOCK) {
            CACHE?.let { return it }
            val loaded = readFromDisk() ?: MailHintRules.Default
            CACHE = loaded
            return loaded
        }
    }

    /** 整份替换（云端包下发、恢复内置都走这里）。 */
    @Synchronized
    fun save(rules: MailHintRules): Boolean {
        val next = if (rules.isEmpty) MailHintRules.Default else rules
        val ok = AtomicWrite.write(file, next.toJson().toString(2))
        if (ok) CACHE = next
        return ok
    }

    /** 只改一组词：删一个词、加一个词都走这条，避免调用点各自拼整份对象。 */
    @Synchronized
    fun update(transform: (MailHintRules) -> MailHintRules): Boolean = save(transform(current()).asEdited())

    fun resetToBuiltIn(): Boolean = save(MailHintRules.Default)

    /** 整份导出：整包备份用，词表也是配置的一部分，换机不该回退成内置那份。 */
    fun toJson(): JSONObject = current().toJson()

    /**
     * 用备份里的词表整份替换，返回总词数。
     *
     * 备份里三组词全空时不动本地：那是「导出时还没改过、也没下载过云端」的状态，
     * 真正的词表在代码里，不能拿一份空表把判据清掉。
     */
    fun restore(root: JSONObject): Int {
        val rules = MailHintRules.fromJson(root)
        if (rules.isEmpty) return 0
        val ok = save(rules)
        return if (ok) rules.strong.size + rules.weak.size + rules.negative.size else 0
    }

    private fun readFromDisk(): MailHintRules? {
        if (!file.exists()) return null
        return runCatching {
            val root = JSONObject(file.readText())
            MailHintRules.fromJson(root).takeIf { !it.isEmpty }
        }.onFailure {
            HyperLog.w(TAG, "read mail hints failed", it)
        }.getOrNull()
    }

    companion object {
        const val FILE_NAME = "mail_hints.json"
        private const val TAG = "HyperCopy-MailHints"

        /** 进程内共享的一份：词表只有一个文件，多实例各存一份只会让改动生效不了。 */
        @Volatile
        private var CACHE: MailHintRules? = null

        private val CACHE_LOCK = Any()
    }
}
