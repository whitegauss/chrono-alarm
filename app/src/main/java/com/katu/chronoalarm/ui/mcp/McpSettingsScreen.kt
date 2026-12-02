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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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

    val logs by repository.observeRecentLogs(50).collectAsState(initial = emptyList())

    var cloudEnabled by remember { mutableStateOf(preferences.cloudSyncEnabled) }
    var cloudUrl by remember { mutableStateOf(preferences.cloudSyncUrl) }
    var cloudToken by remember { mutableStateOf(preferences.cloudSyncToken) }
    var notifyAgent by remember { mutableStateOf(preferences.notifyOnAgentAction) }
    var isSyncing by remember { mutableStateOf(false) }
    var lastSyncStatus by remember { mutableStateOf(preferences.lastSyncStatus) }
    var lastSyncMillis by remember { mutableLongStateOf(preferences.lastSyncMillis) }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "AI連携",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Gemini・Claude・ChatGPT から、普段このアプリを開かずに話しかけるだけでアラームを設定・変更できます。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Main Cloud Sync Card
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
                                text = "自動クラウド同期",
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "AIが設定したアラームを自動で取り込みます",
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
                        label = { Text("接続先サーバー URL") },
                        placeholder = { Text("https://chrono-mcp-alarm.xxx.workers.dev") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = cloudToken,
                        onValueChange = {
                            cloudToken = it
                            preferences.cloudSyncToken = it
                        },
                        label = { Text("同期キー (SYNC_API_TOKEN)") },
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

                    HorizontalDivider()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("AI操作時に通知する", fontWeight = FontWeight.Medium)
                            Text(
                                "アプリを開いていなくても反映を確認できます",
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
                }
            }
        }

        // Quick Guide Card for Gemini / Claude / ChatGPT
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "対応AIアプリでの設定方法",
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "• Gemini: gemini.google.com → 連携サービス → カスタムアプリ追加\n" +
                            "• Claude: 設定 → コネクタ → カスタムコネクタを追加\n" +
                            "• ChatGPT: 設定 → アプリとコネクタ → カスタムコネクタを作成",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (cloudUrl.isNotBlank()) {
                        val mcpEndpoint = "${cloudUrl.trim().trimEnd('/')}/mcp"
                        OutlinedButton(
                            onClick = { copyToClipboard(context, "AI連携URL", mcpEndpoint) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("AI連携用 URL (/mcp) をコピー")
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
                Text("AI操作履歴 (${logs.size})", fontWeight = FontWeight.Bold)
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
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                    )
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
