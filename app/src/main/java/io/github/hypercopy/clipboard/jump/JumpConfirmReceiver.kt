package io.github.hypercopy.clipboard.jump

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import io.github.hypercopy.Config

class JumpConfirmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getLongExtra(Config.EXTRA_PENDING_JUMP_ID, 0L)
        if (id == 0L) return
        // 小岛被点：重新展开成大岛（带按钮），不算确认跳转
        if (intent.action == Config.ACTION_EXPAND_JUMP) {
            PendingJumpCoordinator.expand(context.applicationContext, id)
            return
        }
        if (intent.action != Config.ACTION_CONFIRM_JUMP) return
        val userId = intent.getIntExtra(Config.EXTRA_PENDING_JUMP_USER_ID, -1)
        val choice = intent.getIntExtra(Config.EXTRA_PENDING_JUMP_CHOICE, 0)
        PendingJumpCoordinator.confirm(context.applicationContext, id, userId.takeIf { it >= 0 }, choice)
    }
}
