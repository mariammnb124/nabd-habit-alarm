package com.nabd.habitalarm

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import java.text.SimpleDateFormat
import java.util.*

enum class ChallengeType {
    QR_CODE,      // مسح باركود مخصص
    TEXT_OR_MATH  // كتابة جملة
}

data class HabitAlarm(
    val id: Int,
    val title: String,
    val hasAlarm: Boolean = true,          // هل العادة مرتبطة بمنبه أم متتبع فقط؟
    val hour: Int = 7,
    val minute: Int = 0,
    val isEnabled: Boolean = true,
    val watchUrgentMode: Boolean = true,
    val challengeType: ChallengeType = ChallengeType.TEXT_OR_MATH,
    val customQrValue: String = "NABD_WAKE_UP",
    val challengePhrase: String = "أنا ملتزمة بأهدافي اليوم",
    val completedDates: MutableSet<String> = mutableSetOf() // سجل الأيام المكتملة بصيغة yyyy-MM-dd
)

object DateUtils {
    private val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.ENGLISH)
    private val monthFormat = SimpleDateFormat("yyyy-MM", Locale.ENGLISH)

    fun todayKey(): String = sdf.format(Date())
    fun currentMonthKey(): String = monthFormat.format(Date())

    fun getLast7DaysKeys(): List<Pair<String, String>> {
        val cal = Calendar.getInstance()
        val dayNameFormat = SimpleDateFormat("EEE", Locale("ar"))
        val list = mutableListOf<Pair<String, String>>()
        for (i in 6 downTo 0) {
            val temp = cal.clone() as Calendar
            temp.add(Calendar.DAY_OF_YEAR, -i)
            list.add(sdf.format(temp.time) to dayNameFormat.format(temp.time))
        }
        return list
    }

    fun getCurrentMonthDaysKeys(): List<String> {
        val cal = Calendar.getInstance()
        val maxDay = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val list = mutableListOf<String>()
        for (d in 1..maxDay) {
            cal.set(Calendar.DAY_OF_MONTH, d)
            list.add(sdf.format(cal.time))
        }
        return list
    }
}

object HabitStorage {
    private const val PREFS_NAME = "nabd_habits_prefs"
    private const val KEY_LIST = "habits_list"
    private const val KEY_EMERGENCY_MONTH = "emergency_month"
    private const val KEY_EMERGENCY_COUNT = "emergency_count"
    const val MAX_EMERGENCY_PER_MONTH = 3 // الحد الأقصى لإيقاف الطوارئ شهرياً

    private val gson = Gson()

    fun saveHabits(context: Context, list: List<HabitAlarm>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_LIST, gson.toJson(list)).apply()
    }

    fun loadHabits(context: Context): MutableList<HabitAlarm> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_LIST, null) ?: return mutableListOf()
        val type = object : TypeToken<MutableList<HabitAlarm>>() {}.type
        val loaded: MutableList<HabitAlarm> = gson.fromJson(json, type) ?: mutableListOf()
        // ضمان التوافق مع العادات القديمة المحفوظة مسبقاً
        return loaded.map { it.copy(completedDates = it.completedDates ?: mutableSetOf()) }.toMutableList()
    }

    fun getHabitById(context: Context, id: Int): HabitAlarm? {
        return loadHabits(context).find { it.id == id }
    }

    fun getRemainingEmergencyUses(context: Context): Int {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val savedMonth = prefs.getString(KEY_EMERGENCY_MONTH, "")
        val currentMonth = DateUtils.currentMonthKey()
        if (savedMonth != currentMonth) {
            prefs.edit()
                .putString(KEY_EMERGENCY_MONTH, currentMonth)
                .putInt(KEY_EMERGENCY_COUNT, 0)
                .apply()
            return MAX_EMERGENCY_PER_MONTH
        }
        val used = prefs.getInt(KEY_EMERGENCY_COUNT, 0)
        return (MAX_EMERGENCY_PER_MONTH - used).coerceAtLeast(0)
    }

    fun consumeEmergencyUse(context: Context): Boolean {
        val remaining = getRemainingEmergencyUses(context)
        if (remaining <= 0) return false
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val used = prefs.getInt(KEY_EMERGENCY_COUNT, 0)
        prefs.edit().putInt(KEY_EMERGENCY_COUNT, used + 1).apply()
        return true
    }
}
