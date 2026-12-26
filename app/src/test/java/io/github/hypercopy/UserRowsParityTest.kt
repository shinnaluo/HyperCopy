package io.github.hypercopy

import io.github.hypercopy.clipboard.jump.JumpActionTarget
import io.github.hypercopy.clipboard.jump.needsUserRows
import io.github.hypercopy.clipboard.jump.planJumpActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 候选页的「主用户 / 分身」那几行，判据必须和岛上那排按钮一致。
 *
 * 以前这一页写的是「用户不唯一才补行」，岛上写的是「不唯一的用户里第一个不是默认落点
 * 也给一个按钮」。于是「App 只装在分身里、没装主用户」这种机子上：岛上点得到分身，
 * 从岛体点进候选页却一行用户都没有，点「首选」还按默认用户启动，落在根本没装这个 App
 * 的那一边——同一个链接换个入口就不一样。
 */
class UserRowsParityTest {

    /** 岛上会给用户按钮，就说明这一页得有一行对应的。 */
    private fun islandOffersUsers(
        availableUserIds: List<Int>,
        defaultUserId: Int,
    ): Boolean = planJumpActions(
        choices = emptyList(),
        detectClonedApp = true,
        configuredUserId = AUTO,
        users = availableUserIds.sorted(),
        availableUserIds = availableUserIds.toSet(),
        defaultUserId = defaultUserId,
        autoUserId = AUTO,
    ).any { it is JumpActionTarget.User }

    @Test
    fun `只装在主用户时不补行`() {
        assertFalse("只有一个用户、就是默认落点，岛上也没有按钮，这一页别加噪音行", needsUserRows(listOf(0), 0))
    }

    @Test
    fun `主用户和分身都装着时两行都出`() {
        assertTrue(needsUserRows(listOf(0, 999), 0))
        assertTrue("规则指向分身时同样两行都在", needsUserRows(listOf(0, 999), 999))
    }

    @Test
    fun `只装在分身的 App 也要给一行`() {
        // 回归点：主用户没装、只有分身装着。岛上给一个「分身」按钮，这一页必须也有那一行，
        // 否则从这个入口只能点到「首选」，而它是按默认用户（0）启动，注定失败。
        assertTrue(needsUserRows(listOf(999), 0))
    }

    @Test
    fun `规则指向分身、App 只装在主用户时也给一行`() {
        assertTrue("反过来也一样：默认落点那边没装，另一个用户那一行才有用", needsUserRows(listOf(0), 999))
    }

    @Test
    fun `一个用户都没装时不补行`() {
        assertFalse(needsUserRows(emptyList(), 0))
    }

    @Test
    fun `两边的判据逐种情形一致`() {
        val users = listOf(0, 10, 999)
        val subsets = (0 until (1 shl users.size)).map { mask ->
            users.filterIndexed { index, _ -> mask and (1 shl index) != 0 }
        }
        subsets.forEach { available ->
            users.forEach { default ->
                assertEquals(
                    "available=${available} default=$default 时两边说法不一致",
                    islandOffersUsers(available, default),
                    needsUserRows(available, default),
                )
            }
        }
    }

    @Test
    fun `补行的判据走同一个函数，不再各写一份`() {
        val source = readSource("src/main/java/io/github/hypercopy/clipboard/jump/PendingJumpCoordinator.kt")
        val body = source.substringAfter("private fun cloneChoices(").substringBefore("\n    /** 候选页里选了一条")
        assertTrue("cloneChoices 要调 needsUserRows", body.contains("needsUserRows("))
        assertFalse(
            "旧的「不唯一才补行」判据不能再留着",
            body.contains("availableUsers.size <= 1"),
        )
    }

    private fun readSource(path: String): String =
        java.io.File(path).let { file ->
            if (file.exists()) file.readText() else java.io.File("../$path").readText()
        }

    private companion object {
        const val AUTO = io.github.hypercopy.Config.CLONED_APP_USER_AUTO
    }
}
