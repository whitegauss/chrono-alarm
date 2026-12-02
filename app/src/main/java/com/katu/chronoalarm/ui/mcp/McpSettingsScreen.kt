package com.katu.chronoalarm.ui.mcp

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.katu.chronoalarm.data.AlarmRepository
import com.katu.chronoalarm.data.McpPreferences
import com.katu.chronoalarm.mcp.McpServerService
import com.katu.chronoalarm.mcp.NetworkUtils
import com.katu.chronoalarm.sync.CloudSyncManager
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

@Composable
fun McpSettingsScreen(
    repository: AlarmRepository,
    preferences: McpPreferences,
    cloudSyncManager: CloudSyncManager,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val isRunning by McpServerService.isRunning.collectAsState()
    val lastError by McpServerService.lastError.collectAsState()
    val logs by repository.observeRecentLogs(50).collectAsState(initial = emptyList())

    // Cloud Worker sync state
    var cloudEnabled by remember { mutableStateOf(preferences.cloudSyncEnabled) }
    var cloudUrl by remember { mutableStateOf(preferences.cloudSyncUrl) }
    var cloudToken by remember { mutableStateOf(preferences.cloudSyncToken) }
    var isSyncing by remember { mutableStateOf(false) }
    var lastSyncStatus by remember { mutableStateOf(preferences.lastSyncStatus) }
    var lastSyncMillis by remember { mutableLongStateOf(preferences.lastSyncMillis) }

    // Local embedded MCP server state
    var autoStart by remember { mutableStateOf(preferences.autoStartOnBoot) }
    var notifyAgent by remember { mutableStateOf(preferences.notifyOnAgentAction) }
    var token by remember { mutableStateOf(preferences.getOrCreateToken()) }
    var ipAddresses by remember { mutableStateOf(NetworkUtils.getLocalIpAddresses()) }

    val port = preferences.port
    val primaryUrl = "http://${ipAddresses.firstOrNull() ?: "127.0.0.1"}:$port/mcp"
    val openClawSnippet = """
        {
          "url": "$primaryUrl",
          "transport": "streamable-http",
          "headers": {
            "Authorization": "Bearer $token"
          }
        }
    """.trimIndent()

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "AI連携 (MCP / クラウド同期)",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Muse・Gemini・OpenClaw から日付ベースのアラームを直接操作できます。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Cloud Worker Sync Card (for Muse / Gemini / OpenClaw)
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "クラウドMCP同期 (Muse / Gemini 対応)",
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Cloudflare Worker と15分ごとに自動同期",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = cloudEnabled,
                            onCheckedChange = { enable ->
                                cloudEnabled = enable
                                preferences.cloudSyncUrl = cloudUrl
                                preferences.cloudSyncToken = cloudToken
                                preferences.cloudSyncEnabled = enable
                                if (enable) {
                                    cloudSyncManager.schedulePeriodicSync()
                                } else {
                                    cloudSyncManager.cancelPeriodicSync()
                                }
                            }
                        )
                    }

                    OutlinedTextField(
                        value = cloudUrl,
                        onValueChange = {
                            cloudUrl = it
                            preferences.cloudSyncUrl = it
                        },
                        label = { Text("Worker URL (例: https://chrono-mcp.xxx.workers.dev)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = cloudToken,
                        onValueChange = {
                            cloudToken = it
                            preferences.cloudSyncToken = it
                        },
                        label = { Text("SYNC_API_TOKEN") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = lastSyncStatus,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (lastSyncMillis > 0L) {
                                val syncTime = Instant.ofEpochMilli(lastSyncMillis)
                                    .atZone(ZoneId.systemDefault())
                                    .format(DateTimeFormatter.ofPattern("MM/dd HH:mm:ss"))
                                Text(
                                    text = "最終同期: $syncTime",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Button(
                            enabled = !isSyncing,
                            onClick = {
                                preferences.cloudSyncUrl = cloudUrl
                                preferences.cloudSyncToken = cloudToken
                                isSyncing = true
                                scope.launch {
                                    val result = cloudSyncManager.syncNow()
                                    lastSyncStatus = result.message
                                    lastSyncMillis = preferences.lastSyncMillis
                                    isSyncing = false
                                    Toast.makeText(context, result.message, Toast.LENGTH_SHORT).show()
                                }
                            }
                        ) {
                            Icon(Icons.Default.CloudSync, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(if (isSyncing) "同期中..." else "今すぐ同期")
                        }
                    }

                    if (cloudUrl.isNotBlank()) {
                        val mcpEndpoint = "${cloudUrl.trim().trimEnd('/')}/mcp"
                        OutlinedButton(
                            onClick = { copyToClipboard(context, "Muse/Gemini MCP URL", mcpEndpoint) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Muse / Gemini 用 MCP URL をコピー")
                        }
                    }
                }
            }
        }

        // Local Embedded Server toggle card
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (isRunning) "端末内MCPサーバー稼働中" else "端末内MCPサーバー停止中 (LAN用)",
                                fontWeight = FontWeight.Bold,
                                color = if (isRunning) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "Streamable HTTP (ポート $port)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = isRunning,
                            onCheckedChange = { enable ->
                                preferences.serverEnabled = enable
                                if (enable) {
                                    McpServerService.start(context)
                                } else {
                                    McpServerService.stop(context)
                                }
                            }
                        )
                    }

                    lastError?.let { err ->
                        Text(
                            text = "エラー: $err",
                            color = Color(0xFFEF4444),
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("スマホ再起動時に自動起動", fontWeight = FontWeight.Medium)
                            Text(
                                "普段アプリを開く必要なく裏で待ち受けます",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoStart,
                            onCheckedChange = {
                                autoStart = it
                                preferences.autoStartOnBoot = it
                            }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("AI操作時に通知する", fontWeight = FontWeight.Medium)
                            Text(
                                "裏で設定されたアラームを通知で確認",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = notifyAgent,
                            onCheckedChange = {
                                notifyAgent = it
                                preferences.notifyOnAgentAction = it
                            }
                        )
                    }

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("ローカル接続情報 (Wi-Fi / Tailscale)", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        IconButton(onClick = { ipAddresses = NetworkUtils.getLocalIpAddresses() }) {
                            Icon(Icons.Default.Refresh, contentDescription = "IP更新")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Endpoint URL", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(primaryUrl, fontFamily = FontFamily.Monospace, fontSize = 12.sp)
                        }
                        IconButton(onClick = { copyToClipboard(context, "MCP URL", primaryUrl) }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "URLコピー")
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { copyToClipboard(context, "OpenClaw MCP Config", openClawSnippet) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("設定JSONをコピー")
                        }
                        OutlinedButton(
                            onClick = { token = preferences.regenerateToken() }
                        ) {
                            Text("トークン再生成")
                        }
                    }
                }
            }
        }

        // Agent log header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("AI操作ログ (${logs.size})", fontWeight = FontWeight.Bold)
                if (logs.isNotEmpty()) {
                    TextButton(onClick = { scope.launch { repository.clearLogs() } }) {
                        Text("履歴をクリア")
                    }
                }
            }
        }

        if (logs.isEmpty()) {
            item {
                Text(
                    text = "まだAIからの操作履歴はありません。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            items(logs, key = { it.id }) { log ->
                val timeStr = remember(log.timestampMillis) {
                    Instant.ofEpochMilli(log.timestampMillis)
                        .atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("MM/dd HH:mm:ss"))
                }
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = log.toolName,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (log.success) MaterialTheme.colorScheme.primary else Color(0xFFEF4444)
                            )
                            Text(
                                text = timeStr,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(text = log.summary, fontSize = 13.sp)
                    }
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    cm.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "$label をコピーしました", Toast.LENGTH_SHORT).show()
}
