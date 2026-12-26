package io.github.hypercopy.clipboard.jump

/**
 * 「这条链接该给哪几个按钮」的纯决策。
 *
 * 原来这段判断长在 [PendingJumpCoordinator.jumpActions] 里：一边查设置、一边查包管理器、
 * 一边拼按钮文案，谁也测不了。把「选谁」抽出来之后，调用方只负责把用户列表、可用性
 * 和候选喂进来，剩下的分支（分身歧义、候选两条、单条跳转）全部可以单测。
 */
internal sealed interface JumpActionTarget {
    /** 用某个系统用户启动（主用户 0 / 分身 N）。 */
    data class User(val userId: Int) : JumpActionTarget

    /** 走第 [index] 个候选。 */
    data class Choice(val index: Int) : JumpActionTarget

    /** 直接跳当前目标。 */
    data object Plain : JumpActionTarget
}

/**
 * 决定按钮列表。
 *
 * 分身优先：主用户还是分身，这个选错了链接等于白跳，而且界面上没有别处能改。
 * 只有真的会在多个用户下都装着同一个 App 时才把用户摆上按钮；否则退回候选，
 * 两个按钮写目标 App 名，比「跳转 + 其他」少一次点击。
 *
 * @param choices 同一条链接的退让候选，按规则顺序；只取前两条（小米岛 textButton 上限两项）
 * @param detectClonedApp 设置里是否开了分身检测
 * @param configuredUserId 设置里指定的用户；`Config.CLONED_APP_USER_AUTO` 表示全部
 * @param users 系统里所有用户
 * @param availableUserIds 目标 App 在哪些用户下装着
 * @param defaultUserId 这条规则本来就指向的用户
 */
internal fun planJumpActions(
    choices: List<PendingJump>,
    detectClonedApp: Boolean,
    configuredUserId: Int,
    users: List<Int>,
    availableUserIds: Set<Int>,
    defaultUserId: Int,
    autoUserId: Int,
): List<JumpActionTarget> {
    if (detectClonedApp) {
        val candidateUsers = if (configuredUserId == autoUserId) users else users.filter { it == 0 || it == configuredUserId }
        val available = candidateUsers.filter { it in availableUserIds }
        if (available.size > 1) {
            // 岛上只有两个按钮的位置（候选那条分支也是按这个上限截的）：主用户 + 应用双开
            // 之外还装着一份（手机分身 / 访客 / 儿童空间）时就是三个用户，第三个按钮摆不进去。
            // 这里只给前两个——默认落点排第一，其余按用户表顺序；没进按钮的那个用户在候选页
            // （点岛体）里照旧一行一个，能力不少。
            val ordered = available.sortedBy { if (it == defaultUserId) 0 else 1 }
            return ordered.take(MAX_ISLAND_ACTIONS).map { JumpActionTarget.User(it) }
        }
        if (available.size == 1 && available.first() != defaultUserId) {
            return listOf(JumpActionTarget.User(available.first()))
        }
    }
    val limited = choices.take(MAX_ISLAND_ACTIONS)
    if (limited.size > 1) return limited.indices.map { JumpActionTarget.Choice(it) }
    return listOf(JumpActionTarget.Plain)
}

/**
 * 岛/通知上最多挂几个动作按钮。
 *
 * 小米岛的 textButton 只放得下两项，候选那条分支一直是按这个数截的；分身那条以前没截，
 * 多一套用户空间装着同一个 App 就会摆出第三个按钮。
 */
private const val MAX_ISLAND_ACTIONS = 2

/**
 * 候选页要不要补「主用户 / 分身」那几行。
 *
 * 候选页是岛上那排按钮的完整版：岛上只有两个位置，第三个人摆不进去，剩下的在这一页补。
 * 所以判据不能自己另立一套——[planJumpActions] 给得出用户按钮的情形，这一页就得有一行
 * 对应的，否则同一个链接从岛上点得进分身、从这一页反而选不到那个用户。
 *
 * 具体说：多个用户都装着才有得选；只装在一个非默认用户里时，岛上也给一个「分身」按钮
 * （默认用户那边点下去本来就打不开），这一页同样要给这一行。
 *
 * @param availableUserIds 目标 App 实际装着的用户，已按设置里的「默认分身用户」筛过
 * @param defaultUserId 这条规则本来就指向的用户
 */
internal fun needsUserRows(availableUserIds: List<Int>, defaultUserId: Int): Boolean =
    availableUserIds.size > 1 ||
        (availableUserIds.size == 1 && availableUserIds.first() != defaultUserId)