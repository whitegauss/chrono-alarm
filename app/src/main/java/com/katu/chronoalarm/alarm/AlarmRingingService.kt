package com.katu.chronoalarm.alarm

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.IBinder
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.core.app.NotificationCompat
import com.katu.chronoalarm.ChronoAlarmApp
import com.katu.chronoalarm.R

class AlarmRingingService : Service() {

    private var mediaPlayer: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var currentAlarmId: Long = -1L
    private var currentLabel: String = ""
    private var currentSnoozeMinutes: Int = 5

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                stopAlarmAndSelf()
                return START_NOT_STICKY
            }
            ACTION_SNOOZE -> {
                val app = applicationContext as ChronoAlarmApp
                if (currentAlarmId != -1L) {
                    app.scheduler.scheduleSnooze(currentAlarmId, currentSnoozeMinutes, currentLabel)
                }
                stopAlarmAndSelf()
                return START_NOT_STICKY
            }
            else -> {
                currentAlarmId = intent?.getLongExtra(AlarmReceiver.EXTRA_ALARM_ID, -1L) ?: -1L
                currentLabel = intent?.getStringExtra(AlarmReceiver.EXTRA_ALARM_LABEL).orEmpty()
                currentSnoozeMinutes = intent?.getIntExtra(AlarmReceiver.EXTRA_SNOOZE_MINUTES, 5) ?: 5
                startRingingForeground()
            }
        }
        return START_STICKY
    }

    private fun startRingingForeground() {
        NotificationHelper.ensureChannels(this)

        val fullScreenIntent = Intent(this, AlarmRingingActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, currentAlarmId)
            putExtra(AlarmReceiver.EXTRA_ALARM_LABEL, currentLabel)
            putExtra(AlarmReceiver.EXTRA_SNOOZE_MINUTES, currentSnoozeMinutes)
        }
        val fullScreenPending = PendingIntent.getActivity(
            this,
            100,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopPending = PendingIntent.getService(
            this,
            101,
            Intent(this, AlarmRingingService::class.java).apply { action = ACTION_STOP },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val snoozePending = PendingIntent.getService(
            this,
            102,
            Intent(this, AlarmRingingService::class.java).apply { action = ACTION_SNOOZE },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val title = currentLabel.ifBlank { "アラーム" }
        val notification = NotificationCompat.Builder(this, NotificationHelper.CHANNEL_ALARM_RINGING)
            .setSmallIcon(R.drawable.ic_launcher_vector)
            .setContentTitle(title)
            .setContentText("アラームが鳴っています")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setFullScreenIntent(fullScreenPending, true)
            .addAction(0, "停止", stopPending)
            .addAction(0, "スヌーズ (+${currentSnoozeMinutes}分)", snoozePending)
            .build()

        startForeground(NotificationHelper.NOTIF_ID_RINGING, notification)
        startSoundAndVibration()
    }

    private fun startSoundAndVibration() {
        runCatching {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            mediaPlayer?.release()
            mediaPlayer = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                setDataSource(this@AlarmRingingService, uri)
                isLooping = true
                prepare()
                start()
            }
        }

        runCatching {
            vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
            val pattern = longArrayOf(0, 600, 400, 600, 1000)
            vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
        }
    }

    private fun stopAlarmAndSelf() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        mediaPlayer = null
        runCatching { vibrator?.cancel() }
        vibrator = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        runCatching {
            mediaPlayer?.stop()
            mediaPlayer?.release()
        }
        runCatching { vibrator?.cancel() }
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.katu.chronoalarm.ring.START"
        const val ACTION_STOP = "com.katu.chronoalarm.ring.STOP"
        const val ACTION_SNOOZE = "com.katu.chronoalarm.ring.SNOOZE"
    }
}
