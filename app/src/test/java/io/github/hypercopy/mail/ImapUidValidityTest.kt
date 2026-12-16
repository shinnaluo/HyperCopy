package io.github.hypercopy.mail

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 收信游标能不能继续用。
 *
 * UID 只在同一个 UIDVALIDITY 周期内可比：服务器重建过邮箱时 UIDVALIDITY 会变、UID 从 1
 * 重新数，存的旧游标就成了一个永远追不上的数——`UID n:*` 只回最大的那封，再被「大于游标」
 * 过滤掉，收信从此永久静默，界面上还一直显示「正常」。
 */
class ImapUidValidityTest {

    @Test
    fun parsesUidValidityFromSelectReply() {
        assertEquals(
            1745504886L,
            parseUidValidity(
                listOf(
                    "* 128 EXISTS",
                    "* OK [UIDVALIDITY 1745504886] UIDs valid",
                    "A2 OK [READ-WRITE] SELECT completed",
                ),
            ),
        )
    }

    @Test
    fun parsesWhenTaggedBeforeUntagged() {
        assertEquals(
            42L,
            parseUidValidity(listOf("A2 OK [UIDVALIDITY 42] UIDs valid", "A2 OK done")),
        )
    }

    @Test
    fun missingUidValidityMeansUnknown() {
        assertEquals(0L, parseUidValidity(listOf("* 0 EXISTS", "A2 OK done")))
        assertEquals(0L, parseUidValidity(emptyList()))
        assertEquals(0L, parseUidValidity(listOf("* OK [UIDVALIDITY abc]")))
    }

    @Test
    fun resetsOnlyWhenBothSidesKnownAndDifferent() {
        assertTrue(shouldResetCursor(known = 100L, observed = 200L))
        // 老版本升上来没记过：不能重置，否则第一次检查就把整段「最近几天」的旧码翻出来
        assertFalse(shouldResetCursor(known = 0L, observed = 200L))
        // 服务器没报：判断不了，照旧
        assertFalse(shouldResetCursor(known = 100L, observed = 0L))
        assertFalse(shouldResetCursor(known = 100L, observed = 100L))
    }
}
