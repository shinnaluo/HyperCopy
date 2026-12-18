package io.github.hypercopy.ui.pages.home

import io.github.hypercopy.data.settings.JumpNotificationMode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 首页「跳转通知」那一行的颜色。
 *
 * 关掉跳转通知时原来还挂着绿勾，等于告诉用户「这条没问题」；
 * 现在关掉走中性色，其余模式仍算就绪。
 */
class JumpNotifyToneTest {

    @Test
    fun `关掉跳转通知是中性 不是就绪`() {
        assertEquals(JumpNotifyTone.Neutral, jumpNotifyTone(JumpNotificationMode.None))
    }

    @Test
    fun `普通通知算就绪`() {
        assertEquals(JumpNotifyTone.Ready, jumpNotifyTone(JumpNotificationMode.Normal))
    }

    @Test
    fun `实况与超级岛都算就绪`() {
        assertEquals(JumpNotifyTone.Ready, jumpNotifyTone(JumpNotificationMode.Live))
        assertEquals(JumpNotifyTone.Ready, jumpNotifyTone(JumpNotificationMode.MiuiIsland))
    }
}
