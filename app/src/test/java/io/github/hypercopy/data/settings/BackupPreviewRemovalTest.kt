package io.github.hypercopy.data.settings

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 「导入会删掉本地几条规则」的预估。
 *
 * 这条数直接印在导入确认框上，算小了会让人以为安全：从另一台手机导进来的备份条数常常一样，
 * 但 id 全不同，实际是全删全建。
 */
class BackupPreviewRemovalTest {

    @Test
    fun countsByRemovingLocalIdsMissingInBackup() {
        assertEquals(
            2,
            removedRuleCount(
                localIds = setOf("a", "b", "c"),
                backupIds = setOf("a", "x", "y"),
                backupCount = 3,
                hasRules = true,
            ),
        )
    }

    @Test
    fun sameCountButDifferentIdsStillReportsRemoval() {
        // 另一台手机导过来的备份：条数一样，id 一个都不重合
        assertEquals(
            3,
            removedRuleCount(
                localIds = setOf("a", "b", "c"),
                backupIds = setOf("p", "q", "r"),
                backupCount = 3,
                hasRules = true,
            ),
        )
    }

    @Test
    fun fallsBackToCountWhenBackupHasNoIds() {
        assertEquals(
            4,
            removedRuleCount(
                localIds = setOf("a", "b", "c", "d", "e", "f"),
                backupIds = emptySet(),
                backupCount = 2,
                hasRules = true,
            ),
        )
    }

    @Test
    fun noRulesSectionMeansNothingIsDeleted() {
        assertEquals(
            0,
            removedRuleCount(localIds = setOf("a", "b"), backupIds = emptySet(), backupCount = 0, hasRules = false),
        )
    }
}
