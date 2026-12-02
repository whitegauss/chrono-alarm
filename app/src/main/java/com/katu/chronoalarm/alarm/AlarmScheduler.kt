package com.katu.chronoalarm.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.katu.chronoalarm.MainActivity
import com.katu.chronoalarm.data.AlarmEntity

class AlarmScheduler(private val context: Context) {

    private val alarmManager: AlarmManager?
        get() = context.getSystemService(AlarmManager::class.java)

    fun schedule(alarm: AlarmEntity) {
        if (!alarm.enabled) {
            cancel(alarm.id)
            return
        }
        val triggerMillis = AlarmTimeCalculator.computeFutureTriggerMillis(
            date = alarm.localDate,
            hour = alarm.hour,
            minute = alarm.minute
        ) ?: run {
            cancel(alarm.id)
            return
        }
        scheduleAt(alarm.id, triggerMillis, alarm.label, alarm.snoozeMinutes)
    }

    fun scheduleSnooze(alarmId: Long, snoozeMinutes: Int, label: String) {
        val triggerMillis = System.currentTimeMillis() + snoozeMinutes.coerceAtLeast(1) * 60_000L
        scheduleAt(alarmId, triggerMillis, label, snoozeMinutes)
    }

    private fun scheduleAt(alarmId: Long, triggerMillis: Long, label: String, snoozeMinutes: Int) {
        val manager = alarmManager ?: return
        val fireIntent = buildFirePendingIntent(alarmId, label, snoozeMinutes)
        val showIntent = PendingIntent.getActivity(
            context,
            alarmId.toInt(),
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val canExact = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            manager.canScheduleExactAlarms()
        } else {
            true
        }

        if (canExact) {
            val info = AlarmManager.AlarmClockInfo(triggerMillis, showIntent)
            manager.setAlarmClock(info, fireIntent)
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerMillis, fireIntent)
        }
    }

    fun cancel(alarmId: Long) {
        val manager = alarmManager ?: return
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_TRIGGER_ALARM
        }
        val pending = PendingIntent.getBroadcast(
            context,
            alarmId.toInt(),
            intent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )
        if (pending != null) {
            manager.cancel(pending)
            pending.cancel()
        }
    }

    private fun buildFirePendingIntent(alarmId: Long, label: String, snoozeMinutes: Int): PendingIntent {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            action = AlarmReceiver.ACTION_TRIGGER_ALARM
            putExtra(AlarmReceiver.EXTRA_ALARM_ID, alarmId)
            putExtra(AlarmReceiver.EXTRA_ALARM_LABEL, label)
            putExtra(AlarmReceiver.EXTRA_SNOOZE_MINUTES, snoozeMinutes)
        }
        return PendingIntent.getBroadcast(
            context,
            alarmId.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
