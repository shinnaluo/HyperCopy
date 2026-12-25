package io.github.hypercopy.data.settings

/**
 * 验证码关键词的两份清单怎么合、怎么拆。
 *
 * 以前只有一份 `sms_code_keywords`：用户手填的词和云端短信包追加的词混在一起，撤包时按**值**
 * 从这份清单里删。用户自己敲过一个和包里同名的词，撤包就把他的词一起删掉了——界面上看不出
 * 任何差别，只是「我明明加过这个词」。
 *
 * 现在分两份存：用户词、云端词。读取时合并给取词逻辑用，编辑框里看到的是合并结果，保存时
 * 再把云端那份原样扣回去，只把用户真正新增的词写进用户那份。
 *
 * 这里都是纯函数，不碰 SharedPreferences，方便单测。
 */
internal object SmsKeywordLists {

    /** 两份合并：用户词在前，云端词里没出现过的追加在后。 */
    fun combine(user: List<String>, cloud: List<String>): List<String> {
        if (cloud.isEmpty()) return user
        if (user.isEmpty()) return cloud
        val seen = user.toMutableSet()
        return user + cloud.filter { seen.add(it) }
    }

    /**
     * 用户在编辑框里改完的结果 → 该写回「用户词」的那一份。
     *
     * 编辑框展示的是合并结果，云端词也在里面；用户没动它们时不能把它们变成用户词，
     * 否则撤包就撤不掉了。云端词里用户主动删掉的那些也不会被这里加回去。
     */
    fun userPartOf(edited: List<String>, cloud: List<String>): List<String> {
        if (cloud.isEmpty()) return edited
        val cloudSet = cloud.toSet()
        return edited.filterNot { it in cloudSet }
    }

    /** 从一份清单里去掉若干词，保持原顺序。 */
    fun without(source: List<String>, drop: Collection<String>): List<String> {
        if (source.isEmpty() || drop.isEmpty()) return source
        val dropSet = drop.toSet()
        return source.filterNot { it in dropSet }
    }
}
