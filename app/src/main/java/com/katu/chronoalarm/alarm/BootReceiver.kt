package com.katu.chronoalarm.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.katu.chronoalarm.ChronoAlarmApp
import com.katu.chronoalarm.mcp.McpServerService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action !in SUPPORTED_ACTIONS) return

        val pendingResult = goAsync()
        val app = context.applicationContext as ChronoAlarmApp
        CoroutineScope(Dispatchers.IO).launch {
            try {
                app.repository.rescheduleAllUpcoming()
                if (app.mcpPreferences.cloudSyncEnabled) {
                    app.cloudSyncManager.schedulePeriodicSync()
                }
                if (app.mcpPreferences.serverEnabled && app.mcpPreferences.autoStartOnBoot) {
                    McpServerService.start(context.applicationContext)
                }
            } finally {
                pendingResult.finish()
            }
        }
    }

    companion object {
        private val SUPPORTED_ACTIONS = setOf(
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED
        )
    }
}
