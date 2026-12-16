package com.nabd.habitalarm

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

enum class ChallengeType {
    QR_CODE,      // مسح باركود مخصص
    TEXT_OR_MATH  // كتابة جملة أو حل مسألة
}

data class HabitAlarm(
    val id: Int,
    val title: String,
    val hour: Int,
    val minute: Int,
    val isEnabled: Boolean = true,
    val isCompletedToday: Boolean = false,
    val watchUrgentMode: Boolean = true,
    val challengeType: ChallengeType = ChallengeType.TEXT_OR_MATH,
    val customQrValue: String = "NABD_WAKE_UP",
    val challengePhrase: String = "أنا ملتزمة بأهدافي اليوم"
)

object HabitStorage {
    private const val PREFS_NAME = "nabd_habits_prefs"
    private const val KEY_LIST = "habits_list"
    private val gson = Gson()

    fun saveHabits(context: Context, list: List<HabitAlarm>) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_LIST, gson.toJson(list)).apply()
    }

    fun loadHabits(context: Context): MutableList<HabitAlarm> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val json = prefs.getString(KEY_LIST, null) ?: return mutableListOf()
        val type = object : TypeToken<MutableList<HabitAlarm>>() {}.type
        return gson.fromJson(json, type) ?: mutableListOf()
    }

    fun getHabitById(context: Context, id: Int): HabitAlarm? {
        return loadHabits(context).find { it.id == id }
    }
}
