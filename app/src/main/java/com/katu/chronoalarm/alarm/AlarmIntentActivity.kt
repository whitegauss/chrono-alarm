package com.katu.chronoalarm.alarm

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.AlarmClock
import android.widget.Toast
import com.katu.chronoalarm.ChronoAlarmApp
import com.katu.chronoalarm.MainActivity
import com.katu.chronoalarm.data.AlarmEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Headless transparent Activity that handles standard Android AlarmClock intents
 * (e.g., from Gemini or system voice commands) without forcing the user to open the app UI.
 */
class AlarmIntentActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        when (intent?.action) {
            AlarmClock.ACTION_SET_ALARM -> handleSetAlarm(intent)
            AlarmClock.ACTION_SHOW_ALARMS -> {
                startActivity(Intent(this, MainActivity::class.java))
                finish()
            }
            else -> finish()
        }
    }

    private fun handleSetAlarm(intent: Intent) {
        val hour = intent.getIntExtra(AlarmClock.EXTRA_HOUR, -1)
        val minute = intent.getIntExtra(AlarmClock.EXTRA_MINUTES, 0).coerceIn(0, 59)
        val message = intent.getStringExtra(AlarmClock.EXTRA_MESSAGE).orEmpty()
        val skipUi = intent.getBooleanExtra(AlarmClock.EXTRA_SKIP_UI, true)

        if (hour !in 0..23) {
            startActivity(Intent(this, MainActivity::class.java))
            finish()
            return
        }

        val targetDate = AlarmTimeCalculator.resolveNextDateForTime(hour, minute)
        val app = applicationContext as ChronoAlarmApp

        CoroutineScope(Dispatchers.IO).launch {
            val saved = app.repository.createAlarm(
                date = targetDate,
                hour = hour,
                minute = minute,
                label = message,
                enabled = true,
                source = AlarmEntity.SOURCE_INTENT
            )
            val summary = "${saved.formattedDate} ${saved.formattedTime}" +
                if (saved.label.isNotBlank()) " (${saved.label})" else ""
            app.repository.recordAgentLog("intent_set_alarm", summary, true)

            runOnUiThread {
                Toast.makeText(
                    applicationContext,
                    "ChronoMCP: $summary にアラームを設定しました",
                    Toast.LENGTH_SHORT
                ).show()
                if (!skipUi) {
                    startActivity(Intent(this@AlarmIntentActivity, MainActivity::class.java))
                }
                finish()
            }
        }
    }
}
