package io.github.hypercopy.mail

import io.github.hypercopy.HyperLog.TAG
import io.github.hypercopy.Config
import io.github.hypercopy.HyperLog
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * 只够捡验证码用的 IMAP 客户端。
 *
 * 没有引第三方邮件库：这里只做四件事——登录、选中收件箱、按 UID 取最近几封、读全文。
 * 手写在 `SSLSocket` 上大约三百行，换来的是不往包里塞一个只用得上 5% 的邮件框架。
 *
 * 几条刻意的取舍：
 * - 一律 `BODY.PEEK[]`，`PEEK` 表示「不置已读」——后台把用户的邮件标成已读是不可接受的副作用。
 * - 只读 `INBOX`。QQ 邮箱的「广告邮件」是另一个目录，验证码偶尔会落进去，但这属于用户可选项，
 *   不该默认去扫。
 * - 单封超过 [Config.MAIL_MAX_BODY_BYTES] 直接跳过：验证码邮件都是几 KB，超大的基本是带附件的
 *   营销邮件，读它纯属浪费流量和内存。
 *
 * 失败只分两类：[Outcome.AuthFailed]（授权码错了/被重置，必须让用户重新生成）和
 * [Outcome.NetworkFailed]（连不上、超时、服务器报错，下一轮再试就行）。界面上这两种提示
 * 完全不同，混成一句「检查失败」等于什么都没说。
 */
object ImapClient {
    private const val TIMEOUT_MS = 15_000

    /** 单封邮件最多解析这么多个 part，防畸形邮件把一轮轮询拖住。 */
    private const val MAX_PARTS = 40

    sealed interface Outcome {
        /**
         * @param uidValidity 选中收件箱时服务器报的 UIDVALIDITY，没报（或解析不出）为 0。
         * @param cursorReset 这次是「UID 已经从头重新数过」的判定结果：调用方存的游标不再作数，
         *   本轮是按「最近几天」重新圈的，[list] 里可能夹着早就收到的旧邮件。
         */
        data class Messages(
            val list: List<MailMessage>,
            val uidValidity: Long = 0L,
            val cursorReset: Boolean = false,
        ) : Outcome
        data object AuthFailed : Outcome
        data object NetworkFailed : Outcome
    }

    /**
     * @param body 已解码成纯文本的正文（HTML 会去掉标签），交给验证码提取器直接吃。
     * @param images 正文里的图片原始字节，只在正文取不到码时交给 OCR；最多几张由
     *   [Config.MAIL_OCR_MAX_IMAGES] 控制。
     */
    data class MailMessage(
        val uid: Long,
        val subject: String,
        val body: String,
        val images: List<ByteArray> = emptyList(),
        /** 邮件发出时间（epoch 毫秒）。头里没有 `Date:` 或格式不认识时为 0，表示「不知道」。 */
        val sentAt: Long = 0L,
        /** 发件人：`From:` 头解码后的原文，用来在活动记录里指认是哪一封。 */
        val from: String = "",
    )

    /**
     * 取最近一批邮件。
     *
     * @param sinceUid 游标：只取比它大的 UID。0 表示第一次跑，按「最近 [Config.MAIL_RECENT_DAYS] 天」
     *   圈定范围再取最后 [Config.MAIL_RECENT_MAX] 封，避免把整个收件箱拉下来。
     * @return 结果里的列表按 UID 升序，调用方处理完把最大 UID 存回去即可。
     */
    fun fetchRecent(
        address: String,
        authCode: String,
        sinceUid: Long,
        collectImages: Boolean = true,
        uidValidity: Long = 0L,
    ): Outcome {
        val socket = openSocket() ?: return Outcome.NetworkFailed
        return try {
            socket.use { ssl ->
                val session = Session(ssl)
                session.greet()
                when (val login = session.command("LOGIN ${quote(address)} ${quote(authCode)}")) {
                    is Reply.No -> {
                        HyperLog.d(TAG, "imap login rejected: ${login.detail.take(80)}")
                        // 不是每个 NO 都等于授权码坏了：QQ 在连接数超限、邮箱被锁、系统忙时会回
                        // `NO [LIMIT]` / `NO [UNAVAILABLE]` / `NO [INUSE]`。以前一律当成授权失败，
                        // 一次服务器忙就让首页挂上「授权已失效」，还弹一条让用户去重新生成授权码。
                        if (isAuthFailureReply(login.detail)) {
                            Outcome.AuthFailed
                        } else {
                            Outcome.NetworkFailed
                        }
                    }

                    is Reply.Error -> Outcome.NetworkFailed
                    is Reply.Ok -> {
                        val selected = when (val reply = session.command("SELECT \"INBOX\"")) {
                            is Reply.Ok -> reply
                            else -> return Outcome.NetworkFailed
                        }
                        // UID 只在同一个 UIDVALIDITY 里可比：服务器换过一次，存的游标就是一个
                        // 永远追不上的数（`UID n:*` 在没有更新邮件时只会返回最大的那封，再被
                        // 「大于游标」过滤掉），收信会永久静默。发现不一致就退回按天圈定。
                        val observed = parseUidValidity(selected.lines)
                        val resetCursor = shouldResetCursor(uidValidity, observed)
                        if (resetCursor) {
                            HyperLog.d(TAG, "imap uidvalidity changed, cursor reset")
                        }
                        val uids = session.searchUids(if (resetCursor) 0L else sinceUid)
                        if (uids.isEmpty()) {
                            session.logout()
                            return Outcome.Messages(emptyList(), observed, resetCursor)
                        }
                        val messages = mutableListOf<MailMessage>()
                        uids.forEach { uid ->
                            val raw = session.fetchRaw(uid) ?: return@forEach
                            parse(raw, uid, collectImages)?.let { messages += it }
                        }
                        session.logout()
                        Outcome.Messages(messages, observed, resetCursor)
                    }
                }
            }
        } catch (t: Throwable) {
            // 认证失败有时也以 IO 异常的形式冒出来（服务器直接断链），但绝大多数是网络问题，
            // 归到网络失败让下一轮重试，别让用户以为授权码又坏了
            HyperLog.d(TAG, "imap fetch failed", t)
            Outcome.NetworkFailed
        }
    }

    private fun openSocket(): SSLSocket? = runCatching {
        val raw = Socket()
        raw.connect(InetSocketAddress(Config.MAIL_QQ_IMAP_HOST, Config.MAIL_QQ_IMAP_PORT), TIMEOUT_MS)
        raw.soTimeout = TIMEOUT_MS
        val ssl = (SSLSocketFactory.getDefault() as SSLSocketFactory)
            .createSocket(raw, Config.MAIL_QQ_IMAP_HOST, Config.MAIL_QQ_IMAP_PORT, true) as SSLSocket
        ssl.soTimeout = TIMEOUT_MS
        ssl.startHandshake()
        ssl
    }.getOrNull()

    /** IMAP 的引号字符串：反斜杠和双引号要转义，否则带引号的授权码会把命令截断。 */
    private fun quote(value: String): String =
        "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

    private sealed interface Reply {
        data class Ok(val lines: List<String>) : Reply
        data class No(val detail: String) : Reply
        data object Error : Reply
    }

    /** 一条连接上的会话状态：标签自增、按行读、遇到字面量按长度读字节。 */
    private class Session(private val socket: SSLSocket) {
        private val input: InputStream = socket.inputStream
        private val output: OutputStream = socket.outputStream
        private var tagSeq = 0
        private val buffer = ByteArrayOutputStream(8 * 1024)

        /** 服务器的问候语，`* OK` 之外都不继续。 */
        fun greet() {
            readLine()
        }

        fun command(text: String): Reply {
            val tag = "A${++tagSeq}"
            write("$tag $text\r\n")
            val lines = mutableListOf<String>()
            while (true) {
                val line = readLine() ?: return Reply.Error
                lines += line
                if (line.startsWith("$tag ")) {
                    return when {
                        line.startsWith("$tag OK") -> Reply.Ok(lines)
                        line.startsWith("$tag NO") -> Reply.No(line)
                        else -> Reply.Error
                    }
                }
                // 字面量：行尾是 {字节数}，后面紧跟那么多原始字节，读完再继续读行
                val size = literalSize(line) ?: continue
                // 超限时不能只返回 null 而不消费这些字节：流会错位，后面的命令全成乱码。
                // 直接中止这一条命令，连接留着也没意义了，上层按网络失败处理。
                if (size > Config.MAIL_MAX_BODY_BYTES) return Reply.Error
                readLiteral(size)?.let { buffer.write(it) }
            }
        }

        /** `UID SEARCH` 的结果：一行 `* SEARCH 12 13 14`。 */
        fun searchUids(sinceUid: Long): List<Long> {
            val criteria = if (sinceUid > 0L) {
                "UID ${sinceUid + 1}:*"
            } else {
                "SINCE ${sinceDate(Config.MAIL_RECENT_DAYS)}"
            }
            val reply = command("UID SEARCH $criteria")
            if (reply !is Reply.Ok) return emptyList()
            val all = reply.lines
                .firstOrNull { it.startsWith("* SEARCH") }
                ?.removePrefix("* SEARCH")
                ?.trim()
                ?.split(' ')
                ?.mapNotNull { it.toLongOrNull() }
                .orEmpty()
            // 游标模式下 `UID n:*` 在没有新邮件时会把最大那封也返回，这里再卡一遍
            return all.filter { it > sinceUid }.sorted().takeLast(Config.MAIL_RECENT_MAX)
        }

        /** 取一封邮件的完整原文；超过上限的不读正文，直接跳。 */
        fun fetchRaw(uid: Long): String? {
            buffer.reset()
            val reply = command("UID FETCH $uid (BODY.PEEK[])")
            if (reply !is Reply.Ok) return null
            val bytes = buffer.toByteArray()
            if (bytes.isEmpty() || bytes.size > Config.MAIL_MAX_BODY_BYTES) return null
            // ISO-8859-1 在这里当「字节容器」用：每个字节原样映射成一个字符，后面按头里声明的
            // 编码再转回真字符串，中间不会丢字节
            return String(bytes, Charsets.ISO_8859_1)
        }

        fun logout() {
            runCatching { write("A${++tagSeq} LOGOUT\r\n") }
        }

        private fun write(text: String) {
            output.write(text.toByteArray(Charsets.ISO_8859_1))
            output.flush()
        }

        private fun readLine(): String? {
            val line = ByteArrayOutputStream(256)
            while (true) {
                val b = input.read()
                if (b < 0) return null
                if (b == '\n'.code) break
                if (b != '\r'.code) line.write(b)
                if (line.size() > 16 * 1024) return null
            }
            return String(line.toByteArray(), Charsets.ISO_8859_1)
        }

        private fun readLiteral(size: Int): ByteArray? {
            if (size < 0 || size > Config.MAIL_MAX_BODY_BYTES) return null
            val data = ByteArray(size)
            var read = 0
            while (read < size) {
                val n = input.read(data, read, size - read)
                if (n <= 0) return null
                read += n
            }
            return data
        }

        private fun literalSize(line: String): Int? {
            if (!line.endsWith("}")) return null
            val open = line.lastIndexOf('{')
            if (open < 0) return null
            return line.substring(open + 1, line.length - 1).toIntOrNull()
        }

        private fun sinceDate(days: Int): String {
            val calendar = Calendar.getInstance()
            calendar.add(Calendar.DAY_OF_YEAR, -days)
            // IMAP 的日期固定是 dd-MMM-yyyy 且必须是英文月份缩写，跟着设备语言走服务器会认不出
            return SimpleDateFormat("dd-MMM-yyyy", Locale.ENGLISH).format(calendar.time)
        }
    }

    // ---- MIME 解析 ----

    /**
     * 从原文里取出主题、纯文本正文，以及（可选）图片。
     *
     * 递归处理 `multipart` 类型：优先 `text/plain`，没有再退回 `text/html` 去标签。
     * 图片单独收出来给 OCR 用——验证码印在图里的邮件（Apple、部分银行）正文一个数字都没有，
     * 只靠文本永远取不到。
     *
     * 正文没数字且没有图片时直接返回 null，不必交给后面的链路。
     */
    internal fun parse(raw: String, uid: Long, collectImages: Boolean = true): MailMessage? {
        val split = splitHeaders(raw) ?: return null
        val headers = parseHeaders(split.first)
        val subject = decodeHeader(headers["subject"].orEmpty())
        val images = mutableListOf<ByteArray>()
        val body = if (collectImages) {
            extractText(headers, split.second, images = images)
        } else {
            extractText(headers, split.second)
        }
        if (body.isBlank() && images.isEmpty()) return null
        if (body.none { it.isDigit() } && subject.none { it.isDigit() } && images.isEmpty()) return null
        return MailMessage(
            uid = uid,
            subject = subject.take(200),
            body = body.take(8000),
            images = images,
            sentAt = parseDate(headers["date"]),
            from = parseFrom(headers["from"]),
        )
    }

    /**
     * 发件人：解码后的 `From:` 头，压掉多余空白再截断。
     *
     * 只用来在活动记录里指认「是哪一封」，不参与提码，所以保留「显示名 &lt;地址&gt;」的原始形态最省事——
     * 用户认得出「Apple」也搜得到地址。
     */
    private fun parseFrom(raw: String?): String {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return ""
        return decodeHeader(value)
            .replace(HEADER_SPACES, " ")
            .trim()
            .take(60)
    }

    /**
     * 解析 `Date:` 头。
     *
     * 收件箱里翻出来的旧验证码不能当新码用，所以要知道邮件是什么时候发的。
     * 邮件客户端的日期格式五花八门（有没有星期、有没有秒、时区写成 `+0800` 还是 `GMT`），
     * 这里只试最常见的几种；都认不出来就返回 0，让上层按「不知道」处理，不硬猜。
     */
    private fun parseDate(raw: String?): Long {
        val value = raw?.trim().orEmpty()
        if (value.isEmpty()) return 0L
        DATE_FORMATS.forEach { pattern ->
            val parsed = runCatching {
                SimpleDateFormat(pattern, Locale.ENGLISH).apply { isLenient = true }.parse(value)
            }.getOrNull()
            if (parsed != null) return parsed.time
        }
        return 0L
    }

    private val DATE_FORMATS = listOf(
        "EEE, d MMM yyyy HH:mm:ss Z",
        "d MMM yyyy HH:mm:ss Z",
        "EEE, d MMM yyyy HH:mm Z",
        "d MMM yyyy HH:mm Z",
        "yyyy-MM-dd'T'HH:mm:ssZ",
        "yyyy-MM-dd HH:mm:ss",
    )

    /** 头/体分界：标准是空行，个别客户端发的是裸 LF。 */
    private fun splitHeaders(raw: String): Pair<String, String>? {
        val crlf = raw.indexOf("\r\n\r\n")
        if (crlf >= 0) return raw.substring(0, crlf) to raw.substring(crlf + 4)
        val lf = raw.indexOf("\n\n")
        if (lf >= 0) return raw.substring(0, lf) to raw.substring(lf + 2)
        return null
    }

    /** 折行（下一行以空白开头）要先接回去，否则长 Subject 会被截成好几段。 */
    private fun parseHeaders(head: String): Map<String, String> {
        val result = mutableMapOf<String, String>()
        var currentKey: String? = null
        head.split('\n').forEach { rawLine ->
            val line = rawLine.trimEnd('\r')
            if (line.isEmpty()) return@forEach
            val continuationOf = currentKey
            if ((line.startsWith(' ') || line.startsWith('\t')) && continuationOf != null) {
                // 折行按 RFC 5322 展开：去掉 CRLF、把折行处那段空白算作一个空格。
                // 直接首尾相接会把两个词粘成一个——「Your verification」+「 code is 123456」
                // 变成「verificationcode is 123456」，主题里的关键词整段认不出来。
                val base = result[continuationOf].orEmpty()
                val next = line.trim()
                result[continuationOf] = if (base.isEmpty()) next else "$base $next"
                return@forEach
            }
            val colon = line.indexOf(':')
            if (colon <= 0) return@forEach
            val key = line.substring(0, colon).trim().lowercase()
            result[key] = line.substring(colon + 1).trim()
            currentKey = key
        }
        return result
    }

    /**
     * 递归取文本，顺手把 image part 收进 [images]。
     *
     * 以前这里对每个 part 都调用自己，图片 part 的 base64 会被当成正文返回——
     * 一封只有图片的邮件因此会得到一坨 base64 字符串。现在非 text 的 part 不再进文本通道。
     */
    private fun extractText(
        headers: Map<String, String>,
        body: String,
        depth: Int = 0,
        images: MutableList<ByteArray> = mutableListOf(),
    ): String {
        if (depth > 4) return ""
        val contentType = headers["content-type"].orEmpty()
        val mime = contentType.substringBefore(';').trim().lowercase()

        if (mime.startsWith("multipart/")) {
            val boundary = parameter(contentType, "boundary") ?: return ""
            // 一个畸形邮件能塞几百个 part，截断一下免得把一轮轮询拖长
            val parts = splitParts(body, boundary).take(MAX_PARTS)
            val texts = mutableListOf<String>()
            parts.forEach { part ->
                val split = splitHeaders(part) ?: return@forEach
                val partHeaders = parseHeaders(split.first)
                val partMime = partHeaders["content-type"].orEmpty().substringBefore(';').trim().lowercase()
                if (partMime.startsWith("image/")) {
                    collectImage(partHeaders, split.second, images)
                } else if (partMime.startsWith("multipart/") || partMime.startsWith("text/")) {
                    val text = extractText(partHeaders, split.second, depth + 1, images)
                    if (text.isNotBlank()) texts.add(text)
                }
            }
            // 纯文本优先：HTML 去标签之后常常只剩下一堆样式残渣，验证码反而更散
            return texts.firstOrNull { !it.contains('<') }
                ?: texts.firstOrNull()
                ?: ""
        }

        if (!mime.startsWith("text/")) return ""
        val charset = parameter(contentType, "charset")
        val bytes = decodePart(headers, body)
        if (bytes.isEmpty()) return ""
        val text = decodeCharset(bytes, charset)
        return if (mime == "text/html") stripHtml(text) else text
    }

    /** 图片只留大小合适的几张：图标、追踪像素没有识别价值，超大的基本是海报。 */
    private fun collectImage(headers: Map<String, String>, body: String, images: MutableList<ByteArray>) {
        if (images.size >= Config.MAIL_OCR_MAX_IMAGES) return
        val bytes = decodePart(headers, body)
        if (bytes.size < Config.MAIL_OCR_MIN_IMAGE_BYTES) return
        if (bytes.size > Config.MAIL_OCR_MAX_IMAGE_BYTES) return
        images.add(bytes)
    }

    /** 把一个 part 的正文解成字节：base64 / quoted-printable / 原样。 */
    private fun decodePart(headers: Map<String, String>, body: String): ByteArray {
        val encoding = headers["content-transfer-encoding"].orEmpty().lowercase()
        return when {
            // 用 java.util.Base64 而不是 android.util.Base64：这段是纯逻辑，
            // 换成 JDK 那套之后单测能真的跑一遍 base64 邮件（android.util 在 JVM 单测里只返回默认值 null）
            encoding.contains("base64") -> runCatching {
                java.util.Base64.getMimeDecoder().decode(body.filterNot { it.isWhitespace() })
            }.getOrDefault(ByteArray(0))

            encoding.contains("quoted-printable") -> quotedPrintable(body)
            else -> body.toByteArray(Charsets.ISO_8859_1)
        }
    }

    private fun splitParts(body: String, boundary: String): List<String> {
        val marker = "--$boundary"
        return body.split(marker)
            .drop(1)
            // 结束标记是 `--boundary--`
            .filterNot { it.startsWith("--") }
            .map { it.trimStart('\r', '\n') }
    }

    /**
     * 参数名就那么几个（boundary / charset / name / filename），编译好的正则按名字留一份。
     *
     * 一封多段邮件每个 Part 都要问一次 content-type 参数，原来每次都新编一个正则。
     * 并发下可能算两遍，结果一样，不必加锁。
     */
    private val parameterRegexes = java.util.concurrent.ConcurrentHashMap<String, Regex>()

    private fun parameter(contentType: String, name: String): String? {
        val regex = parameterRegexes.getOrPut(name) { Regex("(?i)$name\\s*=\\s*\"?([^\";\\r\\n]+)\"?") }
        return regex.find(contentType)?.groupValues?.getOrNull(1)?.trim()
    }

    /**
     * 按声明的 charset 译码；没声明（或声明成不认识的编码）时先严格试 UTF-8，再退 gb18030。
     *
     * 兜底顺序不能靠 `String(bytes, UTF_8)` 来判断：它对非法字节只是塞个替换字符，永远不抛异常，
     * 于是排在后面的 gb18030 一辈子轮不到。国产通知类邮件常有的那种「正文是 GBK、Content-Type 里
     * 不写 charset」就被整段译成乱码——数字是 ASCII 侥幸还在，可「验证码」这类关键词全糊了，
     * 提取器认不出来，这封邮件等于白收。所以先让解码器在非法字节上报错，抓到了才换 gb18030。
     */
    private fun decodeCharset(bytes: ByteArray, charset: String?): String {
        val declared = charset?.trim()?.takeIf { it.isNotEmpty() }?.let { name ->
            runCatching { java.nio.charset.Charset.forName(name) }.getOrNull()
        }
        if (declared != null) return String(bytes, declared)
        val strictUtf8 = runCatching {
            Charsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT)
                .decode(java.nio.ByteBuffer.wrap(bytes))
                .toString()
        }
        return strictUtf8.getOrElse {
            runCatching { String(bytes, java.nio.charset.Charset.forName("gb18030")) }
                .getOrElse { String(bytes, Charsets.UTF_8) }
        }
    }

    /** `=XX` 与软换行 `=\r\n`；顺手把裸 CRLF 归一成空格，否则提取器会被断行挡住。 */
    private fun quotedPrintable(text: String): ByteArray {
        val out = ByteArrayOutputStream(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '=' -> {
                    when {
                        i + 1 < text.length && (text[i + 1] == '\r' || text[i + 1] == '\n') -> {
                            // 软换行：吞掉等号和换行
                            i += 2
                            if (i < text.length && text[i - 1] == '\r' && text[i] == '\n') i++
                        }

                        i + 2 < text.length -> {
                            val hex = text.substring(i + 1, i + 3)
                            val value = hex.toIntOrNull(16)
                            if (value == null) {
                                out.write(c.code)
                                i++
                            } else {
                                out.write(value)
                                i += 3
                            }
                        }

                        else -> {
                            out.write(c.code)
                            i++
                        }
                    }
                }

                c == '\r' || c == '\n' -> {
                    out.write(' '.code)
                    i++
                }

                else -> {
                    out.write(c.code)
                    i++
                }
            }
        }
        return out.toByteArray()
    }

    /** 常见的排版命名实体。只收看着正常、不该出现在验证码附近的那些。 */
    private val ENTITIES = mapOf(
        "&mdash;" to "—",
        "&ndash;" to "–",
        "&hellip;" to "…",
        "&ldquo;" to "“",
        "&rdquo;" to "”",
        "&lsquo;" to "‘",
        "&rsquo;" to "’",
        "&middot;" to "·",
        "&times;" to "×",
        "&copy;" to "©",
        "&reg;" to "®",
        "&ensp;" to " ",
        "&emsp;" to " ",
        "&thinsp;" to " ",
    )

    private val NAMED_ENTITIES_REGEX = Regex(ENTITIES.keys.joinToString("|") { Regex.escape(it) })

    /**
     * `stripHtml` / `parseFrom` 用到的固定正则，全部提到属性上。
     *
     * 以前每封邮件都在函数体里就地 new 一遍：轮询一次收件箱要清洗几十封 HTML 正文，
     * 等于白编译上百个正则。这些模式不随参数变化，编译一次就够。
     */
    private val SCRIPT_STYLE_TAG = Regex("(?is)<(script|style)[^>]*>.*?</\\1>")
    private val BR_TAG = Regex("(?i)<br\\s*/?>")
    private val INLINE_TAG = Regex(
        """(?i)</?(?:b|i|u|s|em|strong|span|font|a|small|big|mark|sub|sup|wbr|abbr|cite|code|label)(?:\s[^>]*)?/?>""",
    )
    private val ANY_TAG = Regex("(?s)<[^>]+>")
    private val HEX_ENTITY = Regex("&#[xX]([0-9a-fA-F]{1,6});")
    private val DEC_ENTITY = Regex("&#(\\d{1,6});")
    private val ZERO_WIDTH = Regex("[\\u200b\\u200c\\u200d\\ufeff]")
    private val INLINE_SPACES = Regex("[ \\t\\u00a0]+")
    private val NEWLINE_RUN = Regex("\\s*\\n\\s*")
    private val HEADER_SPACES = Regex("\\s+")

    /** 主题里的 `=?UTF-8?B?...?=` 编码词。 */
    private val ENCODED_WORD = Regex("(?i)=\\?([^?]+)\\?([BbQq])\\?([^?]*)\\?=")

    /** 两个相邻编码词之间的空白：`?=` + 空白 + `=?`，按 RFC 2047 要当不存在。 */
    private val ENCODED_WORD_GAP = Regex("(\\?=)\\s+(=\\?)")

    /**
     * 去标签 + 解开常见实体 + 压空白：够提取器按「验证码 123456」这种形态匹配。
     *
     * 行内标签和块级标签要分开处理：`验<b>证</b>码` 如果按块级那样换成空格，
     * 就变成「验 证 码」，关键词再也认不出来；`<b>12</b><b>3456</b>` 更惨，
     * 一个验证码会被切成两半。行内标签直接删掉，块级标签才留空格。
     *
     * 顺带清掉零宽字符——有些邮件为了防爬，会在数字中间插 `&#8203;`。
     */
    private fun stripHtml(html: String): String {
        return html
            .replace(SCRIPT_STYLE_TAG, " ")
            .replace(BR_TAG, " ")
            .replace(INLINE_TAG, "")
            .replace(ANY_TAG, " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            // 排版用的命名实体：不换掉的话正文里会留下「&mdash;」「&hellip;」这种原文，
            // 夹在关键词和码中间时还会把两者的距离撑开
            .replace(NAMED_ENTITIES_REGEX) { ENTITIES[it.value] ?: it.value }
            // 十六进制数字实体（`&#x2014;`），零宽字符也有用这种写法插的
            .replace(HEX_ENTITY) { match ->
                match.groupValues[1].toIntOrNull(16)?.toChar()?.toString().orEmpty()
            }
            // 数字实体放在零宽字符清理之前：`&#8203;` 要先变回真正的零宽字符才清得掉
            .replace(DEC_ENTITY) { match ->
                match.groupValues[1].toIntOrNull()?.toChar()?.toString().orEmpty()
            }
            .replace(ZERO_WIDTH, "")
            .replace(INLINE_SPACES, " ")
            .replace(NEWLINE_RUN, "\n")
            .trim()
    }

    /** 主题里的 `=?UTF-8?B?...?=` 编码词，不解码的话中文主题会是一串乱码。 */
    private fun decodeHeader(value: String): String {
        if (!value.contains("=?")) return value
        // 相邻两个编码词之间的空白要吞掉：一个长中文主题常常被拆成好几段编码词，
        // 中间那处折行按 RFC 2047 不算字符。刚把折行改成补空格之后，这里必须配套，
        // 否则「=?…?= =?…?=」解出来会平白多出空格，把连着的数字或词隔开。
        val joined = ENCODED_WORD_GAP.replace(value) { match ->
            match.groupValues[1] + match.groupValues[2]
        }
        return ENCODED_WORD.replace(joined) { match ->
            val charset = match.groupValues[1]
            val encoding = match.groupValues[2].uppercase()
            val data = match.groupValues[3]
            // 用 java.util.Base64 而不是 android.util.Base64：解码是纯逻辑，
            // 放在 JVM 单测里能跑，android.util 只能靠 Robolectric 或真机
            val bytes = if (encoding == "B") {
                runCatching { java.util.Base64.getMimeDecoder().decode(data) }.getOrNull()
            } else {
                quotedPrintable(data.replace('_', ' '))
            }
            if (bytes == null) match.value else decodeCharset(bytes, charset)
        }
    }
}

private val UID_VALIDITY_REGEX = Regex("\\[UIDVALIDITY\\s+(\\d+)\\]", RegexOption.IGNORE_CASE)

/**
 * 从 `SELECT` 的应答里挑出 UIDVALIDITY。
 *
 * 服务器把它塞在一条 untagged 提示里：`* OK [UIDVALIDITY 1745504886] UIDs valid`。
 * 没这一行（少数服务器省略）或格式不认识时返回 0，表示「这轮判断不了」，不做游标重置。
 */
internal fun parseUidValidity(lines: List<String>): Long =
    lines.firstNotNullOfOrNull { line ->
        UID_VALIDITY_REGEX.find(line)?.groupValues?.getOrNull(1)?.toLongOrNull()
    } ?: 0L

/**
 * 存的游标还能不能用。
 *
 * 老版本升上来时 `known` 是 0（从没记过），这时一律不重置——否则第一次检查就会把整段
 * 「最近几天」的旧验证码翻出来。两头都拿得到才敢比，比出不同就是服务器换过 UID 编号。
 */
internal fun shouldResetCursor(known: Long, observed: Long): Boolean =
    known > 0L && observed > 0L && known != observed

/**
 * 这条 `NO` 到底是不是「授权码不对」。
 *
 * 只有明确指向凭据的回复才算授权失败：QQ 在授权码错误/被重置时给的是
 * `NO [AUTHENTICATIONFAILED] Login fail. Please enter your authorization code to login`。
 * 其余 NO 多半是临时的——连接数超限 `[LIMIT]`、邮箱被别的客户端占用 `[INUSE]`、
 * 系统忙 `[UNAVAILABLE]`——下一轮重试就好，不该把首页顶成「授权已失效」再弹一条让用户重生成授权码。
 *
 * 拿不准时一律按临时失败处理：多等一轮只损失 15 分钟；误报一次则要用户白折腾一次授权码。
 */
internal fun isAuthFailureReply(detail: String): Boolean {
    if (detail.isBlank()) return false
    val upper = detail.uppercase()
    return AUTH_FAILURE_MARKERS.any { upper.contains(it) }
}

private val AUTH_FAILURE_MARKERS = listOf(
    "AUTHENTICATIONFAILED",
    "AUTHENTICATION FAILED",
    "LOGIN FAIL",
    "LOGINFAIL",
    "INVALID USER",
    "INVALID PASSWORD",
    "AUTHORIZATION CODE",
    "授权码",
)
