package com.katu.chronoalarm.data

import android.content.Context
import android.content.SharedPreferences
import java.security.SecureRandom

class McpPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // Embedded local MCP server settings
    var serverEnabled: Boolean
        get() = prefs.getBoolean(KEY_SERVER_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_SERVER_ENABLED, value).apply()

    var autoStartOnBoot: Boolean
        get() = prefs.getBoolean(KEY_AUTO_START, true)
        set(value) = prefs.edit().putBoolean(KEY_AUTO_START, value).apply()

    var notifyOnAgentAction: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_AGENT, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFY_AGENT, value).apply()

    var port: Int
        get() = prefs.getInt(KEY_PORT, DEFAULT_PORT)
        set(value) = prefs.edit().putInt(KEY_PORT, value.coerceIn(1024, 65535)).apply()

    // Cloud Worker sync settings (for Muse / Gemini / OpenClaw remote MCP)
    var cloudSyncEnabled: Boolean
        get() = prefs.getBoolean(KEY_CLOUD_SYNC_ENABLED, false)
        set(value) = prefs.edit().putBoolean(KEY_CLOUD_SYNC_ENABLED, value).apply()

    var cloudSyncUrl: String
        get() = prefs.getString(KEY_CLOUD_SYNC_URL, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_CLOUD_SYNC_URL, value.trim().trimEnd('/')).apply()

    var cloudSyncToken: String
        get() = prefs.getString(KEY_CLOUD_SYNC_TOKEN, "").orEmpty()
        set(value) = prefs.edit().putString(KEY_CLOUD_SYNC_TOKEN, value.trim()).apply()

    var lastSyncMillis: Long
        get() = prefs.getLong(KEY_LAST_SYNC_MILLIS, 0L)
        set(value) = prefs.edit().putLong(KEY_LAST_SYNC_MILLIS, value).apply()

    var lastSyncStatus: String
        get() = prefs.getString(KEY_LAST_SYNC_STATUS, "未同期").orEmpty()
        set(value) = prefs.edit().putString(KEY_LAST_SYNC_STATUS, value).apply()

    fun getOrCreateToken(): String {
        val existing = prefs.getString(KEY_TOKEN, null)
        if (!existing.isNullOrBlank()) return existing
        return regenerateToken()
    }

    fun regenerateToken(): String {
        val bytes = ByteArray(24)
        SecureRandom().nextBytes(bytes)
        val token = "cmcp_" + bytes.joinToString("") { "%02x".format(it) }
        prefs.edit().putString(KEY_TOKEN, token).apply()
        return token
    }

    companion object {
        private const val PREFS_NAME = "chrono_mcp_prefs"
        private const val KEY_SERVER_ENABLED = "mcp_server_enabled"
        private const val KEY_AUTO_START = "mcp_auto_start_on_boot"
        private const val KEY_NOTIFY_AGENT = "mcp_notify_agent_action"
        private const val KEY_PORT = "mcp_port"
        private const val KEY_TOKEN = "mcp_bearer_token"

        private const val KEY_CLOUD_SYNC_ENABLED = "cloud_sync_enabled"
        private const val KEY_CLOUD_SYNC_URL = "cloud_sync_url"
        private const val KEY_CLOUD_SYNC_TOKEN = "cloud_sync_token"
        private const val KEY_LAST_SYNC_MILLIS = "cloud_last_sync_millis"
        private const val KEY_LAST_SYNC_STATUS = "cloud_last_sync_status"

        const val DEFAULT_PORT = 8765
    }
}
