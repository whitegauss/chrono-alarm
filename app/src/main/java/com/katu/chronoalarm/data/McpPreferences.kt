package com.katu.chronoalarm.data

import android.content.Context
import android.content.SharedPreferences
import java.security.SecureRandom

class McpPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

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
        const val DEFAULT_PORT = 8765
    }
}
