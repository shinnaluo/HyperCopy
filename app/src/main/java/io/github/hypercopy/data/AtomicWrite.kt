package io.github.hypercopy.data

import java.io.File
import java.io.FileOutputStream

/**
 * 落盘只走这一条路：新内容先写临时文件、把旧文件留一份 `.bak`、再改名顶上去。
 *
 * 原来所有 JSON 都是 `file.writeText(...)`——它先截断再写。写一半被系统杀掉（用户强行划掉、
 * 内存紧张、断电）就留下一个半截文件，而 `readRules` 读到坏 JSON 的兜底是「当作空列表」。
 * 于是下一次改动（哪怕只是启停一条规则）就会把这个空列表写回去，**整库规则就没了**。
 * 这里做三件事：
 *
 * 1. 新内容先落到 `<file>.tmp`，写完 `sync` 再改名——任何时刻主文件要么是旧的完整版、要么是新的完整版；
 * 2. 替换前把旧的完整内容抄到 `<file>.bak`，真遇到半截文件至少还有上一版可退；
 * 3. 读取时按调用方给的解析器判有效，主文件解析不出来就退回 `.bak`。
 */
internal object AtomicWrite {

    private const val TMP_SUFFIX = ".tmp"
    private const val BAK_SUFFIX = ".bak"

    fun write(file: File, text: String): Boolean {
        val tmp = File(file.parentFile, file.name + TMP_SUFFIX)
        val bak = File(file.parentFile, file.name + BAK_SUFFIX)
        return runCatching {
            FileOutputStream(tmp).use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
                out.flush()
                // 不 sync 的话，改名成功了内容还在页缓存里，断电后留下一个长度为 0 的文件
                out.fd.sync()
            }
            if (file.exists()) {
                runCatching { file.copyTo(bak, overwrite = true) }
            }
            if (!tmp.renameTo(file)) {
                // 同一个目录下改名一般都能成；真失败就退回覆盖写，别让改动丢掉
                file.writeText(text)
                tmp.delete()
            }
            true
        }.getOrElse {
            tmp.delete()
            false
        }
    }

    /**
     * 读出第一个能解析成功的内容：优先主文件，主文件缺了或解析不出来再退 `.bak`。
     *
     * [parse] 返回 null 表示这段文本读不懂（半截 JSON、字段被删坏），这里就会去试备份。
     * 两边都读不懂返回 null，由调用方决定是「当作没有」还是报错。
     */
    fun <T : Any> read(file: File, parse: (String) -> T?): T? {
        candidates(file).forEach { candidate ->
            val text = runCatching { candidate.readText() }.getOrNull()
            if (text.isNullOrBlank()) return@forEach
            parse(text)?.let { return it }
        }
        return null
    }

    /**
     * 删掉这条数据的全部痕迹：主文件、`.bak`、可能残留的 `.tmp`。
     *
     * 只删主文件是不够的——读取时会退 `.bak`，删完重启又「复活」。清空跳转历史、恢复完
     * 清空快照这些地方必须走这里。
     */
    fun delete(file: File) {
        listOf("", BAK_SUFFIX, TMP_SUFFIX).forEach { suffix ->
            runCatching { File(file.parentFile, file.name + suffix).delete() }
        }
    }

    /** 主文件 + 备份，按优先级排列；都不存在时返回空列表。 */
    private fun candidates(file: File): List<File> {
        val bak = File(file.parentFile, file.name + BAK_SUFFIX)
        return listOfNotNull(file.takeIf { it.exists() }, bak.takeIf { it.exists() })
    }
}

/**
 * 判断一次 [AtomicWrite.write] 到底成不成，唯一依据是它返回的那个 Boolean。
 *
 * [AtomicWrite.write] 内部已经把异常全吞成 `false`，所以 `runCatching { write(...) }.isSuccess`
 * 只说明「你没抛异常」，永远是 `true`——磁盘满、改名失败、退化成覆盖写也失败，全都被当成写成功。
 * 之前快照与活动记录两处就是这么写的：写失败照样报「已保存」。
 */
internal fun Result<Boolean>.writeOk(): Boolean = getOrDefault(false)