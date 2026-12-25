package io.github.hypercopy

import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「这次备份里没带凭据」这句话导入时必须真的兑现。
 *
 * 导出侧关掉「包含授权码」时，会把跳过的键名写进 `redacted`，同时把那段 KDoc 承诺成
 * 「导入后对应项是未配置状态」。但 `importSettings` 只覆盖出现过的键、不动其它键，
 * 于是目标机原来那份授权码会原地留着：界面显示「已填写 · 末四位 XXXX」，
 * 实际用的是上一个账号的凭据。这个缺口不报错，只在换机/把备份发给别人时才显形。
 */
class BackupRedactedSecretsSourceTest {

    private fun source(path: String): String =
        File("src/main/java/io/github/hypercopy/$path").takeIf { it.exists() }?.readText().orEmpty()

    private val backup = source("data/settings/FullBackup.kt")
    private val settings = source("data/settings/SettingsRepository.kt")

    @Test
    fun `导入时读取脱敏名单并清掉对应凭据`() {
        assertTrue("导入应读 redacted", backup.contains("optJSONArray(\"redacted\")"))
        assertTrue("导入应清掉脱敏键", backup.contains("clearRedactedSecrets(redactedNames)"))
    }

    @Test
    fun `清理范围限制在凭据键上`() {
        assertTrue(settings.contains("fun clearRedactedSecrets(names: Collection<String>)"))
        // 手改过的备份不该能借这个名单删掉别的设置
        assertTrue(settings.contains("val targets = names.filter { it in SECRET_KEYS }"))
        assertTrue(settings.contains("targets.forEach { remove(it) }"))
    }
}
