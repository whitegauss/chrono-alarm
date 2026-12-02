package com.katu.chronoalarm.sync

import android.app.job.JobParameters
import android.app.job.JobService
import com.katu.chronoalarm.ChronoAlarmApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class CloudSyncJobService : JobService() {
    private var syncJob: Job? = null

    override fun onStartJob(params: JobParameters?): Boolean {
        val app = applicationContext as ChronoAlarmApp
        if (!app.mcpPreferences.cloudSyncEnabled) {
            jobFinished(params, false)
            return false
        }
        syncJob = CoroutineScope(Dispatchers.IO).launch {
            try {
                app.cloudSyncManager.syncNow()
            } finally {
                jobFinished(params, false)
            }
        }
        return true
    }

    override fun onStopJob(params: JobParameters?): Boolean {
        syncJob?.cancel()
        return true
    }
}
