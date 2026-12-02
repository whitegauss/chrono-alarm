package com.katu.chronoalarm

import android.app.Application
import com.katu.chronoalarm.alarm.AlarmScheduler
import com.katu.chronoalarm.alarm.NotificationHelper
import com.katu.chronoalarm.data.AlarmRepository
import com.katu.chronoalarm.data.AppDatabase
import com.katu.chronoalarm.data.McpPreferences
import com.katu.chronoalarm.sync.CloudSyncManager

class ChronoAlarmApp : Application() {
    lateinit var database: AppDatabase
        private set
    lateinit var scheduler: AlarmScheduler
        private set
    lateinit var mcpPreferences: McpPreferences
        private set
    lateinit var repository: AlarmRepository
        private set
    lateinit var cloudSyncManager: CloudSyncManager
        private set

    override fun onCreate() {
        super.onCreate()
        NotificationHelper.ensureChannels(this)
        database = AppDatabase.getInstance(this)
        scheduler = AlarmScheduler(this)
        mcpPreferences = McpPreferences(this)
        repository = AlarmRepository(
            dao = database.alarmDao(),
            scheduler = scheduler,
            onAgentNotification = { title, msg ->
                if (mcpPreferences.notifyOnAgentAction) {
                    NotificationHelper.notifyAgentAction(this, title, msg)
                }
            }
        )
        cloudSyncManager = CloudSyncManager(this, repository, mcpPreferences)
        if (mcpPreferences.cloudSyncEnabled) {
            cloudSyncManager.schedulePeriodicSync()
        }
    }
}
