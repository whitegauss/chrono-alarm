package com.katu.chronoalarm.mcp

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.katu.chronoalarm.ChronoAlarmApp
import com.katu.chronoalarm.MainActivity
import com.katu.chronoalarm.R
import com.katu.chronoalarm.alarm.NotificationHelper
import io.ktor.server.cio.CIO
import io.ktor.server.engine.ApplicationEngine
import io.ktor.server.engine.embeddedServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class McpServerService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverEngine: ApplicationEngine? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopServerAndSelf()
            return START_NOT_STICKY
        }

        val app = applicationContext as ChronoAlarmApp
        val port = app.mcpPreferences.port
        startForegroundNotification(port)
        startKtorServer(app, port)
        return START_STICKY
    }

    private fun startForegroundNotification(port: Int) {
        NotificationHelper.ensureChannels(this)
        val openAppPending = PendingIntent.getActivity(
            this,
            200,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopPending = PendingIntent.getService(
            this,
            201,
            Intent(this, McpServerService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val ip = NetworkUtils.getLocalIpAddresses().firstOrNull() ?: "127.0.0.1"
        val notification = NotificationCompat.Builder(this, NotificationHelper.CHANNEL_MCP_SERVER)
            .setSmallIcon(R.drawable.ic_launcher_vector)
            .setContentTitle("ChronoMCP サーバー稼働中")
            .setContentText("http://$ip:$port/mcp")
            .setOngoing(true)
            .setContentIntent(openAppPending)
            .addAction(0, "停止", stopPending)
            .build()

        startForeground(NotificationHelper.NOTIF_ID_MCP_SERVER, notification)
    }

    private fun startKtorServer(app: ChronoAlarmApp, port: Int) {
        if (serverEngine != null) return
        serviceScope.launch {
            runCatching {
                val handler = McpProtocolHandler(app.repository)
                val engine = embeddedServer(CIO, host = "0.0.0.0", port = port) {
                    configureMcpRoutes(
                        handler = handler,
                        tokenProvider = { app.mcpPreferences.getOrCreateToken() }
                    )
                }
                serverEngine = engine
                engine.start(wait = false)
                _isRunning.value = true
                _lastError.value = null
            }.onFailure { e ->
                _isRunning.value = false
                _lastError.value = e.message ?: "サーバー起動に失敗しました"
                stopSelf()
            }
        }
    }

    private fun stopServerAndSelf() {
        runCatching { serverEngine?.stop(300, 1000) }
        serverEngine = null
        _isRunning.value = false
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        runCatching { serverEngine?.stop(300, 1000) }
        serverEngine = null
        _isRunning.value = false
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.katu.chronoalarm.mcp.START"
        const val ACTION_STOP = "com.katu.chronoalarm.mcp.STOP"

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        private val _lastError = MutableStateFlow<String?>(null)
        val lastError: StateFlow<String?> = _lastError.asStateFlow()

        fun start(context: Context) {
            val intent = Intent(context, McpServerService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, McpServerService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
