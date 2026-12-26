package io.github.hypercopy.clipboard.jump

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 岛/通知上那几个按钮到底给谁。
 *
 * 这段分支以前藏在 `PendingJumpCoordinator.jumpActions` 里，同时依赖设置、包管理器、
 * 系统用户列表和 `PendingIntent`，只能靠真机试；抽成纯函数后，几个最容易错的组合
 * （开了分身但只有主用户装着、指定了分身却只装了主用户、候选正好两条）可以钉死。
 */
class JumpActionPlanTest {

    private fun jump(packageName: String) = PendingJump.IntentJump(
        title = "规则",
        // 单测里 android.* 全都是返回值默认值（setPackage 会返回 null），包名直接走构造参数
        intent = Intent("android.intent.action.VIEW"),
        packageName = packageName,
    )

    private val choices = listOf(jump("com.a"), jump("com.b"))

    private fun plan(
        choices: List<PendingJump> = this.choices,
        detectClonedApp: Boolean = false,
        configuredUserId: Int = AUTO,
        users: List<Int> = listOf(0),
        availableUserIds: Set<Int> = setOf(0),
        defaultUserId: Int = 0,
    ) = planJumpActions(
        choices = choices,
        detectClonedApp = detectClonedApp,
        configuredUserId = configuredUserId,
        users = users,
        availableUserIds = availableUserIds,
        defaultUserId = defaultUserId,
        autoUserId = AUTO,
    )

    @Test
    fun twoChoicesBecomeTwoChoiceButtons() {
        assertEquals(
            listOf(JumpActionTarget.Choice(0), JumpActionTarget.Choice(1)),
            plan(detectClonedApp = false),
        )
    }

    @Test
    fun choicesAreCappedAtTwoBecauseIslandOnlyFitsTwoButtons() {
        val three = listOf(jump("com.a"), jump("com.b"), jump("com.c"))
        assertEquals(2, plan(choices = three).size)
    }

    @Test
    fun threeUsersWithTheAppKeepOnlyTwoButtonsAndDefaultGoesFirst() {
        // 主用户 + 应用双开 + 手机分身都装着同一个 App：岛只有两个位置，
        // 默认落点（这里是主用户）必须排在第一个，超出的那个用户在候选页里仍有单独一行
        assertEquals(
            listOf(JumpActionTarget.User(0), JumpActionTarget.User(5)),
            plan(
                detectClonedApp = true,
                users = listOf(0, 5, 10),
                availableUserIds = setOf(0, 5, 10),
                defaultUserId = 0,
            ),
        )
    }

    @Test
    fun defaultUserKeptFirstEvenWhenItIsNotTheFirstUserInTheTable() {
        // 规则指向分身 5：三个用户都在时，第一个按钮得是 5，不然两个按钮都是「别的用户」
        assertEquals(
            listOf(JumpActionTarget.User(5), JumpActionTarget.User(0)),
            plan(
                detectClonedApp = true,
                users = listOf(0, 5, 10),
                availableUserIds = setOf(0, 5, 10),
                defaultUserId = 5,
            ),
        )
    }

    @Test
    fun singleChoiceFallsBackToPlainJump() {
        assertEquals(listOf(JumpActionTarget.Plain), plan(choices = listOf(jump("com.a"))))
    }

    @Test
    fun clonedAppWithOnlyMainUserInstalledKeepsCandidateButtons() {
        // 只装了主用户：没有歧义，别把「主用户」摆上按钮白占一格
        assertEquals(
            listOf(JumpActionTarget.Choice(0), JumpActionTarget.Choice(1)),
            plan(detectClonedApp = true, users = listOf(0, 5), availableUserIds = setOf(0)),
        )
    }

    @Test
    fun clonedAppInstalledForTwoUsersGivesOneButtonPerUser() {
        assertEquals(
            listOf(JumpActionTarget.User(0), JumpActionTarget.User(5)),
            plan(detectClonedApp = true, users = listOf(0, 5), availableUserIds = setOf(0, 5)),
        )
    }

    @Test
    fun configuredClonedUserNarrowsButKeepsMainUser() {
        // 指定分身 5 时只留「主用户 + 它自己」：user 10 即使装着也不进按钮，
        // 但主用户仍然保留——它是规则的默认落点，藏起来反而要多点一次
        assertEquals(
            listOf(JumpActionTarget.User(0), JumpActionTarget.User(5)),
            plan(detectClonedApp = true, configuredUserId = 5, users = listOf(0, 5, 10), availableUserIds = setOf(0, 5, 10)),
        )
    }

    @Test
    fun singleNonDefaultUserStillGetsItsOwnButton() {
        // 规则指向主用户，但只有分身装着：必须给分身一个按钮，否则点了必然启动失败
        assertEquals(
            listOf(JumpActionTarget.User(5)),
            plan(detectClonedApp = true, users = listOf(0, 5), availableUserIds = setOf(5), defaultUserId = 0),
        )
    }

    @Test
    fun ruleAlreadyPointingAtThatUserFallsBackToCandidates() {
        // 规则本来就指向分身 5、也只有它装着：没有歧义可消，退回候选按钮而不是只给一个「跳转」
        assertEquals(
            listOf(JumpActionTarget.Choice(0), JumpActionTarget.Choice(1)),
            plan(detectClonedApp = true, users = listOf(0, 5), availableUserIds = setOf(5), defaultUserId = 5),
        )
    }

    @Test
    fun clonedDetectionOffIgnoresUserBooks() {
        assertEquals(
            listOf(JumpActionTarget.Choice(0), JumpActionTarget.Choice(1)),
            plan(detectClonedApp = false, users = listOf(0, 5), availableUserIds = setOf(0, 5)),
        )
    }

    private companion object {
        /** 与 `Config.CLONED_APP_USER_AUTO` 同一个值；这里单独写死，免得测试依赖常量是否被改。 */
        const val AUTO = -1
    }
}