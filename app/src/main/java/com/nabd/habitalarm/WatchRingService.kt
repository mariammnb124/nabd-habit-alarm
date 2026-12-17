package com.nabd.habitalarm

import android.app.*
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.*
import androidx.core.app.NotificationCompat

class WatchRingService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var ringCount = 0
    private var habitId: Int = -1
    private var habitTitle: String = "تذكير عادة"
    private var urgentMode: Boolean = true
    private var isRunning = false

    companion object {
        const val CHANNEL_ID = "nabd_watch_urgent_channel"
        const val FOREGROUND_ID = 9999
        const val EXTRA_HABIT_ID = "extra_habit_id"
        const val EXTRA_HABIT_TITLE = "extra_habit_title"
        const val EXTRA_URGENT_MODE = "extra_urgent_mode"
        const val ACTION_STOP_ALARM = "com.nabd.habitalarm.ACTION_STOP_ALARM"
    }

    private val ringRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            ringCount++
            sendWatchPulseNotification(ringCount)
            if (urgentMode) {
                // إرسال نبضة إشعار جديدة كل 6 ثوانٍ لإجبار الساعة على الرنين المستمر
                handler.postDelayed(this, 6000L)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP_ALARM) {
            stopAlarmAndService()
            return START_NOT_STICKY
        }

        habitId = intent?.getIntExtra(EXTRA_HABIT_ID, -1) ?: -1
        habitTitle = intent?.getStringExtra(EXTRA_HABIT_TITLE) ?: "حان وقت العادة!"
        urgentMode = intent?.getBooleanExtra(EXTRA_URGENT_MODE, true) ?: true

        startForeground(FOREGROUND_ID, buildForegroundNotification())

        if (!isRunning) {
            isRunning = true
            ringCount = 0
            handler.post(ringRunnable)
        }

        // فتح شاشة التحدي فوق شاشة القفل على الموبايل
        val dismissIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            putExtra("ACTIVE_ALARM_ID", habitId)
        }
        startActivity(dismissIntent)

        return START_STICKY
    }

    private fun buildForegroundNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            putExtra("ACTIVE_ALARM_ID", habitId)
        }
        val pendingIntent = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("تنبيه نشط: $habitTitle")
            .setContentText("افتحي التطبيق على الموبايل لإتمام التحدي وإيقاف الساعة")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setOngoing(true)
            .setFullScreenIntent(pendingIntent, true)
            .build()
    }

    private fun sendWatchPulseNotification(pulseNumber: Int) {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val openIntent = Intent(this, MainActivity::class.java).apply {
            putExtra("ACTIVE_ALARM_ID", habitId)
        }
        val pendingIntent = PendingIntent.getActivity(
            this, pulseNumber, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("⏰ $habitTitle (تنبيه #$pulseNumber)")
            .setContentText("لن يتوقف الرنين إلا من الموبايل!")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setContentIntent(pendingIntent)
            .setAutoCancel(false)
            .build()

        manager.notify(1000 + pulseNumber, notification)
    }

    private fun stopAlarmAndService() {
        isRunning = false
        handler.removeCallbacks(ringRunnable)
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.cancelAll()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val alarmSound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            val audioAttributes = AudioAttributes.Builder()
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .setUsage(AudioAttributes.USAGE_ALARM)
                .build()

            val channel = NotificationChannel(
                CHANNEL_ID,
                "تنبيهات الساعة الذكية الملحة",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "إشعارات متكررة لإيقاظ الساعة الذكية"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 800, 300, 800)
                setSound(alarmSound, audioAttributes)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacks(ringRunnable)
        super.onDestroy()
    }
}
