package com.classrecorder.app.service

import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.classrecorder.app.data.repository.ClassRecorderRepository
import com.classrecorder.app.domain.NextAlarmTarget
import com.classrecorder.app.domain.ScheduleCalculator
import com.classrecorder.app.domain.ScheduledSlotInstance
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

object AlarmScheduler {

    private const val REQUEST_CODE_START = 4001
    private const val REQUEST_CODE_STOP = 4002

    fun canScheduleExactAlarms(context: Context): Boolean {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            alarmManager.canScheduleExactAlarms()
        } else {
            true
        }
    }

    fun cancelAll(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val startIntent = Intent(context, ScheduleAlarmReceiver::class.java).apply {
            action = ScheduleAlarmReceiver.ACTION_ALARM_START_SLOT
        }
        val stopIntent = Intent(context, ScheduleAlarmReceiver::class.java).apply {
            action = ScheduleAlarmReceiver.ACTION_ALARM_STOP_SLOT
        }
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_START,
            startIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )?.let { alarmManager.cancel(it) }

        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_STOP,
            stopIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )?.let { alarmManager.cancel(it) }
    }

    private val alarmMutex = kotlinx.coroutines.sync.Mutex()

    private fun cancelStartAlarmOnly(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val startIntent = Intent(context, ScheduleAlarmReceiver::class.java).apply {
            action = ScheduleAlarmReceiver.ACTION_ALARM_START_SLOT
        }
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_START,
            startIntent,
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        )?.let { alarmManager.cancel(it) }
    }

    suspend fun scheduleNextUpcomingStartOnly(
        context: Context,
        repository: ClassRecorderRepository,
        now: ZonedDateTime = ZonedDateTime.now()
    ): ScheduledSlotInstance? {
        alarmMutex.lock()
        try {
            val settings = repository.preferences.getSettings()
            if (!settings.scheduleEnabled) {
                cancelStartAlarmOnly(context)
                return null
            }

            val periods = repository.getPeriods()
            val slots = repository.getTimetableSlots()
            val skippedKeys = repository.getSkippedKeysFrom(LocalDate.now().toString())
            val nextStart = ScheduleCalculator.findNextUpcomingSlot(
                now = now,
                periods = periods,
                timetableSlots = slots,
                skippedKeys = skippedKeys,
                startBufferSeconds = settings.startBufferSeconds,
                endBufferSeconds = settings.endBufferSeconds,
                zoneId = ZoneId.systemDefault()
            )
            if (nextStart == null) {
                cancelStartAlarmOnly(context)
                return null
            }
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            val triggerAtMs = nextStart.effectiveStart.toInstant().toEpochMilli()
            val pi = buildStartPendingIntent(context, nextStart)
            alarmManager.cancel(pi)
            scheduleStartAlarmClockOrFallback(context, alarmManager, triggerAtMs, pi)
            return nextStart
        } finally {
            alarmMutex.unlock()
        }
    }

    suspend fun rescheduleNextAlarm(
        context: Context,
        repository: ClassRecorderRepository,
        now: ZonedDateTime = ZonedDateTime.now(),
        afterJustFinishedPeriodId: Long? = null,
        hasActiveRecording: Boolean? = null
    ): NextAlarmTarget? {
        alarmMutex.lock()
        try {
            cancelAll(context)
            val settings = repository.preferences.getSettings()
            if (!settings.scheduleEnabled) return null

            val periods = repository.getPeriods()
            val slots = repository.getTimetableSlots()
            val skippedKeys = repository.getSkippedKeysFrom(LocalDate.now().toString())
            val zoneId = ZoneId.systemDefault()
            val activeRecording = hasActiveRecording ?: ClassRecorderService.isActivelyRecordingScheduledSlot()

            val plan = ScheduleCalculator.computeAlarmPlan(
                now = now,
                periods = periods,
                timetableSlots = slots,
                skippedKeys = skippedKeys,
                startBufferSeconds = settings.startBufferSeconds,
                endBufferSeconds = settings.endBufferSeconds,
                zoneId = zoneId,
                afterJustFinishedPeriodId = afterJustFinishedPeriodId,
                hasActiveRecording = activeRecording
            )

            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

            plan.nextStart?.let { nextStart ->
                val triggerAtMs = nextStart.effectiveStart.toInstant().toEpochMilli()
                val pi = buildStartPendingIntent(context, nextStart)
                scheduleStartAlarmClockOrFallback(context, alarmManager, triggerAtMs, pi)
            }

            plan.activeStop?.let { activeStop ->
                val triggerAtMs = activeStop.effectiveEnd.toInstant().toEpochMilli()
                val pi = buildStopPendingIntent(context, activeStop)
                scheduleExactOrFallback(context, alarmManager, triggerAtMs, pi)
            }

            return plan.displayTarget
        } finally {
            alarmMutex.unlock()
        }
    }

    @SuppressLint("ScheduleExactAlarm", "MissingPermission")
    private fun scheduleStartAlarmClockOrFallback(
        context: Context,
        alarmManager: AlarmManager,
        triggerAtMs: Long,
        operation: PendingIntent
    ) {
        val safeTrigger = triggerAtMs.coerceAtLeast(System.currentTimeMillis() + 500L)
        if (canScheduleExactAlarms(context)) {
            val showIntent = Intent(context, com.classrecorder.app.MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val showPi = PendingIntent.getActivity(
                context,
                901,
                showIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            runCatching {
                alarmManager.setAlarmClock(
                    AlarmManager.AlarmClockInfo(safeTrigger, showPi),
                    operation
                )
                return
            }
        }
        scheduleExactOrFallback(context, alarmManager, safeTrigger, operation)
    }

    @SuppressLint("ScheduleExactAlarm", "MissingPermission")
    private fun scheduleExactOrFallback(
        context: Context,
        alarmManager: AlarmManager,
        triggerAtMs: Long,
        pendingIntent: PendingIntent
    ) {
        val safeTrigger = triggerAtMs.coerceAtLeast(System.currentTimeMillis() + 500L)
        if (canScheduleExactAlarms(context)) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTrigger, pendingIntent)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeTrigger, pendingIntent)
        }
    }

    private fun buildStartPendingIntent(
        context: Context,
        instance: ScheduledSlotInstance
    ): PendingIntent {
        val intent = Intent(context, ScheduleAlarmReceiver::class.java).apply {
            action = ScheduleAlarmReceiver.ACTION_ALARM_START_SLOT
            putExtra(ClassRecorderService.EXTRA_DATE_ISO, instance.dateIso)
            putExtra(ClassRecorderService.EXTRA_DAY_OF_WEEK, instance.date.dayOfWeek.value)
            putExtra(ClassRecorderService.EXTRA_PERIOD_ID, instance.period.id)
            putExtra(ClassRecorderService.EXTRA_PERIOD_ORDER, instance.period.orderIndex)
            putExtra(ClassRecorderService.EXTRA_PERIOD_NAME, instance.period.name)
            putExtra(ClassRecorderService.EXTRA_COURSE_NAME, instance.slot.courseName)
            putExtra(ClassRecorderService.EXTRA_START_MINUTE, instance.period.startMinuteOfDay)
            putExtra(ClassRecorderService.EXTRA_END_MINUTE, instance.period.endMinuteOfDay)
            putExtra(
                ClassRecorderService.EXTRA_END_EPOCH_MS,
                instance.effectiveEnd.toInstant().toEpochMilli()
            )
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_START,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun buildStopPendingIntent(
        context: Context,
        instance: ScheduledSlotInstance
    ): PendingIntent {
        val intent = Intent(context, ScheduleAlarmReceiver::class.java).apply {
            action = ScheduleAlarmReceiver.ACTION_ALARM_STOP_SLOT
            putExtra(ClassRecorderService.EXTRA_PERIOD_ID, instance.period.id)
        }
        return PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_STOP,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
