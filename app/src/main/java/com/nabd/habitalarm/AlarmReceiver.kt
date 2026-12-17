package com.nabd.habitalarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar

class AlarmReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val habitId = intent.getIntExtra(WatchRingService.EXTRA_HABIT_ID, -1)
        val habitTitle = intent.getStringExtra(WatchRingService.EXTRA_HABIT_TITLE) ?: "حان وقت العادة"
        val urgentMode = intent.getBooleanExtra(WatchRingService.EXTRA_URGENT_MODE, true)

        val serviceIntent = Intent(context, WatchRingService::class.java).apply {
            putExtra(WatchRingService.EXTRA_HABIT_ID, habitId)
            putExtra(WatchRingService.EXTRA_HABIT_TITLE, habitTitle)
            putExtra(WatchRingService.EXTRA_URGENT_MODE, urgentMode)
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.startForegroundService(serviceIntent)
        } else {
            context.startService(serviceIntent)
        }

        // إعادة جدولة المنبه لليوم التالي تلقائياً
        val habit = HabitStorage.getHabitById(context, habitId)
        if (habit != null && habit.isEnabled) {
            AlarmScheduler.scheduleHabit(context, habit)
        }
    }
}

object AlarmScheduler {

    /**
     * بيعيد تسجيل كل المنبهات المحفوظة. بيتنادى بعد إعادة تشغيل الموبايل،
     * وبعد تحديث التطبيق، ومع كل فتح للتطبيق كخط أمان إضافي.
     */
    fun rescheduleAll(context: Context) {
        HabitStorage.loadHabits(context).forEach { habit ->
            if (habit.hasAlarm && habit.isEnabled) {
                scheduleHabit(context, habit)
            } else {
                cancelHabit(context, habit.id)
            }
        }
    }

    fun scheduleHabit(context: Context, habit: HabitAlarm) {
        if (!habit.hasAlarm || !habit.isEnabled) return
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra(WatchRingService.EXTRA_HABIT_ID, habit.id)
            putExtra(WatchRingService.EXTRA_HABIT_TITLE, habit.title)
            putExtra(WatchRingService.EXTRA_URGENT_MODE, habit.watchUrgentMode)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            habit.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, habit.hour)
            set(Calendar.MINUTE, habit.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !alarmManager.canScheduleExactAlarms()) {
            // إذن المنبهات الدقيقة مقفول: بنسجل منبه تقريبي بدل ما التطبيق يسكت
            // من غير أي منبه، وواجهة التطبيق بتشرح للمستخدمة إنه ممكن يتأخر.
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                calendar.timeInMillis,
                pendingIntent
            )
        } else {
            alarmManager.setExactAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                calendar.timeInMillis,
                pendingIntent
            )
        }
    }

    fun cancelHabit(context: Context, habitId: Int) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val intent = Intent(context, AlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            habitId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)
    }
}
