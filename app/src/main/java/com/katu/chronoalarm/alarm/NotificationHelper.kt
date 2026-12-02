package com.katu.chronoalarm.alarm

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import androidx.core.app.NotificationCompat
import com.katu.chronoalarm.R

object NotificationHelper {
    const val CHANNEL_ALARM_RINGING = "chrono_alarm_ringing"
    const val CHANNEL_MCP_SERVER = "chrono_mcp_server"
    const val CHANNEL_AGENT_EVENTS = "chrono_agent_events"

    const val NOTIF_ID_RINGING = 1001
    const val NOTIF_ID_MCP_SERVER = 2001

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val ringingChannel = NotificationChannel(
            CHANNEL_ALARM_RINGING,
            "アラーム鳴動",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "設定した時刻のアラーム鳴動通知"
            setSound(null, null) // Audio is played by AlarmRingingService
            enableVibration(false)
            lockscreenVisibility = android.app.Notification.VISIBILITY_PUBLIC
        }

        val mcpChannel = NotificationChannel(
            CHANNEL_MCP_SERVER,
            "AI連携 (MCPサーバー)",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "端末内MCPサーバーのバックグラウンド常駐ステータス"
        }

        val agentEventsChannel = NotificationChannel(
            CHANNEL_AGENT_EVENTS,
            "AIによるアラーム操作",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "AIエージェントがアラームを設定・変更したときの通知"
        }

        manager.createNotificationChannel(ringingChannel)
        manager.createNotificationChannel(mcpChannel)
        manager.createNotificationChannel(agentEventsChannel)
    }

    fun notifyAgentAction(context: Context, title: String, message: String) {
        ensureChannels(context)
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val notification = NotificationCompat.Builder(context, CHANNEL_AGENT_EVENTS)
            .setSmallIcon(R.drawable.ic_launcher_vector)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setAutoCancel(true)
            .build()
        manager.notify((System.currentTimeMillis() % 100000).toInt() + 3000, notification)
    }
}
