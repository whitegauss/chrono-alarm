package com.katu.chronoalarm.data

import android.content.Context
import android.content.SharedPreferences

class McpPreferences(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var notifyOnAgentAction: Boolean
        get() = prefs.getBoolean(KEY_NOTIFY_AGENT, true)
        set(value) = prefs.edit().putBoolean(KEY_NOTIFY_AGENT, value).apply()

    // Cloud sync settings for Gemini / Claude / ChatGPT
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

    companion object {
        private const val PREFS_NAME = "chrono_mcp_prefs"
        private const val KEY_NOTIFY_AGENT = "mcp_notify_agent_action"
        private const val KEY_CLOUD_SYNC_ENABLED = "cloud_sync_enabled"
        private const val KEY_CLOUD_SYNC_URL = "cloud_sync_url"
        private const val KEY_CLOUD_SYNC_TOKEN = "cloud_sync_token"
        private const val KEY_LAST_SYNC_MILLIS = "cloud_last_sync_millis"
        private const val KEY_LAST_SYNC_STATUS = "cloud_last_sync_status"
    }
}
