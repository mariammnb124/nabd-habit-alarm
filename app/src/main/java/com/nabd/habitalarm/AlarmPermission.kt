package com.nabd.habitalarm

import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast

/**
 * فحص أذونات المنبه وتوجيه المستخدمة للإعدادات.
 * من غير الفحص ده، أي إذن مقفول كان بيسيب التطبيق ساكت من غير أي تنبيه.
 */
object AlarmPermission {

    /** هل مسموح للمنبه إنه يشتغل في الثانية المحددة بالظبط؟ */
    fun canScheduleExactAlarms(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        return alarmManager.canScheduleExactAlarms()
    }

    /** هل مسموح لإشعار المنبه إنه يفتح الشاشة لوحده؟ (أندرويد ١٤ وأحدث) */
    fun canUseFullScreenIntent(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return true
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        return notificationManager.canUseFullScreenIntent()
    }

    fun openExactAlarmSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    fun openFullScreenIntentSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return
        val intent = Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
            data = Uri.parse("package:${context.packageName}")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }

    /** تنبيه واضح وقت تسجيل منبه تقريبي، بدل السكوت. */
    fun warnIfInexact(context: Context) {
        if (canScheduleExactAlarms(context)) return
        Toast.makeText(
            context,
            "المنبه اتسجل بشكل تقريبي لأن إذن «المنبهات والتذكيرات» مقفول، فممكن يتأخر دقايق. تقدري تفعّليه من الإعدادات.",
            Toast.LENGTH_LONG
        ).show()
    }
}
