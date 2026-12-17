package com.nabd.habitalarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * أندرويد بيمسح كل المنبهات المسجلة مع إعادة تشغيل الموبايل، فالمستقبل ده
 * بيعيد تسجيل كل المنبهات المحفوظة بعد الريستارت وبعد تحديث التطبيق.
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            "android.intent.action.QUICKBOOT_POWERON",
            "com.htc.intent.action.QUICKBOOT_POWERON" -> AlarmScheduler.rescheduleAll(context)
        }
    }
}
