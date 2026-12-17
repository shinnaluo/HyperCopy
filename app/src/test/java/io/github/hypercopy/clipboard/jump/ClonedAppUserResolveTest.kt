package io.github.hypercopy.clipboard.jump

import io.github.hypercopy.Config
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * 设置里配的「默认分身用户」还能不能用。
 *
 * 出过错的情形：用户把分身删了，设置里还留着旧用户号，之后每次跳转都往不存在的用户里
 * 启动——预检不过、或者启动直接失败，用户只看到「复制了链接没反应」。
 */
class ClonedAppUserResolveTest {

    private val existing = setOf(0, 10, 999)

    @Test
    fun autoMeansNotConfigured() {
        assertNull(resolveClonedAppUserId(Config.CLONED_APP_USER_AUTO, existing))
    }

    @Test
    fun existingCloneUserIsUsed() {
        assertEquals(10, resolveClonedAppUserId(10, existing))
    }

    @Test
    fun deletedCloneUserFallsBack() {
        assertNull(resolveClonedAppUserId(11, existing))
    }

    @Test
    fun mainUserStaysExplicit() {
        // 0 是主用户，永远存在；保持显式，启动路径不变
        assertEquals(0, resolveClonedAppUserId(0, existing))
        assertEquals(0, resolveClonedAppUserId(0, emptySet()))
    }

    @Test
    fun unknownUserListFallsBackInsteadOfGuessing() {
        // 读不到用户列表（Shizuku 没连上）时不能假设分身还在，也不能当主用户跳
        assertNull(resolveClonedAppUserId(10, emptySet()))
    }
}
