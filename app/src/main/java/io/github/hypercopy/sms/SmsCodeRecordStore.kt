package io.github.hypercopy.sms

import android.content.Context
import io.github.hypercopy.HyperLog
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * 一条提取记录。
 *
 * 对应 XposedSmsCode 的「验证码记录」和 ShortX 流程里那个「数据库」分支：短信发出去之后
 * 用户往往要回头找「刚才那个码是多少」，通知被划掉就没了，记录页是最后一道保险。
 */
data class SmsCodeRecord(
    val time: Long,
    val sender: String,
    val company: String,
    val code: String,
    val copied: Boolean,
    val filled: Boolean,
)

/**
 * 记录存成应用私有目录下的一个 JSON 文件，最多留 50 条，先进先出。
 *
 * 没走数据库：几十条的对象用 Room 得配注解处理器、加依赖，收益不够。
 * 这里读写都很小，同步加锁即可。数据不会离开本机，卸载应用即随目录一起清掉。
 */
object SmsCodeRecordStore {
    private const val TAG = "HyperCopy"
    private const val FILE_NAME = "sms_code_records.json"
    private const val MAX_RECORDS = 50

    private val lock = Any()

    fun load(context: Context): List<SmsCodeRecord> = synchronized(lock) {
        read(file(context))
    }

    fun append(context: Context, record: SmsCodeRecord): List<SmsCodeRecord> = synchronized(lock) {
        val merged = (listOf(record) + read(file(context))).take(MAX_RECORDS)
        write(file(context), merged)
        merged
    }

    fun clear(context: Context) {
        synchronized(lock) {
            runCatching { file(context).delete() }
                .onFailure { HyperLog.d(TAG, "clear sms code records failed", it) }
        }
    }

    /**
     * 通知上的「填入」成功之后回写状态。
     *
     * 只改最近一条同码且还没标过的记录：自动填入失败时留的那条，用户后来点了按钮补填进去，
     * 记录页不该还写着「已复制」。
     */
    fun markFilled(context: Context, code: String) {
        synchronized(lock) {
            val records = read(file(context))
            val index = records.indexOfFirst { it.code == code && !it.filled }
            if (index < 0) return
            val updated = records.toMutableList()
            updated[index] = records[index].copy(filled = true)
            write(file(context), updated)
        }
    }

    /** 单条删除，按时间戳定位（时间戳就是我们给记录用的 id）。 */
    fun remove(context: Context, time: Long) {
        synchronized(lock) {
            val records = read(file(context))
            val kept = records.filterNot { it.time == time }
            if (kept.size == records.size) return
            write(file(context), kept)
        }
    }

    private fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    private fun read(target: File): List<SmsCodeRecord> {
        if (!target.exists()) return emptyList()
        return runCatching {
            val array = JSONArray(target.readText())
            buildList {
                for (i in 0 until array.length()) {
                    val item = array.optJSONObject(i) ?: continue
                    add(
                        SmsCodeRecord(
                            time = item.optLong("time"),
                            sender = item.optString("sender"),
                            company = item.optString("company"),
                            code = item.optString("code"),
                            copied = item.optBoolean("copied"),
                            filled = item.optBoolean("filled"),
                        ),
                    )
                }
            }
        }.getOrElse {
            HyperLog.d(TAG, "read sms code records failed", it)
            emptyList()
        }
    }

    private fun write(target: File, records: List<SmsCodeRecord>) {
        runCatching {
            val array = JSONArray()
            records.forEach { record ->
                array.put(
                    JSONObject()
                        .put("time", record.time)
                        .put("sender", record.sender)
                        .put("company", record.company)
                        .put("code", record.code)
                        .put("copied", record.copied)
                        .put("filled", record.filled),
                )
            }
            target.writeText(array.toString())
        }.onFailure { HyperLog.d(TAG, "write sms code records failed", it) }
    }
}