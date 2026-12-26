package com.muir.bear.data

import com.muir.bear.domain.Muscles
import com.muir.bear.domain.WeekPlan
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * A setting's key, type and default in one place. Values are still stored as text in the
 * `setting` table (keys in [Settings]), so nothing about the database changes; this only stops
 * each screen from parsing the text and repeating the default its own way.
 *
 * Read in a screen with `Prefs.X.state()` (ui/Components.kt), elsewhere with `dao.get(Prefs.X)`.
 */
sealed class Pref<T>(val key: String, val default: T) {
    abstract fun parse(raw: String?): T
    abstract fun format(value: T): String
    /** The default as it would be typed into a settings field ("" for "not set"). */
    val defaultText: String get() = default?.let { format(it) } ?: ""
}

class IntPref(key: String, default: Int) : Pref<Int>(key, default) {
    override fun parse(raw: String?) = number(raw)?.toInt() ?: default
    override fun format(value: Int) = value.toString()
}

class DoublePref(key: String, default: Double) : Pref<Double>(key, default) {
    override fun parse(raw: String?) = number(raw) ?: default
    override fun format(value: Double) = if (value == Math.floor(value)) value.toLong().toString() else value.toString()
}

/** Stored as "1" / "0"; anything else (or unset) means the default. */
class BoolPref(key: String, default: Boolean) : Pref<Boolean>(key, default) {
    override fun parse(raw: String?) = when (raw?.trim()) { "1" -> true; "0" -> false; else -> default }
    override fun format(value: Boolean) = if (value) "1" else "0"
}

class TextPref(key: String, default: String) : Pref<String>(key, default) {
    override fun parse(raw: String?) = raw ?: default
    override fun format(value: String) = value
}

/** A whole number that may be unset ("" or missing = null), e.g. an epoch day. */
class OptionalLongPref(key: String) : Pref<Long?>(key, null) {
    override fun parse(raw: String?) = raw?.trim()?.toLongOrNull()
    override fun format(value: Long?) = value?.toString() ?: ""
}

class OptionalIntPref(key: String) : Pref<Int?>(key, null) {
    override fun parse(raw: String?) = raw?.trim()?.toIntOrNull()
    override fun format(value: Int?) = value?.toString() ?: ""
}

/** Exercise ids, comma-separated. A new one of these must also be moved in ExerciseTidy.join. */
class IdsPref(key: String) : Pref<List<Long>>(key, emptyList()) {
    override fun parse(raw: String?) = raw.orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }.distinct()
    override fun format(value: List<Long>) = value.joinToString(",")
}

/** The three muscles at most, by their [Muscles.all] names; anything else is dropped. */
class MusclesPref(key: String) : Pref<List<String>>(key, emptyList()) {
    override fun parse(raw: String?) = raw.orEmpty().split(',').mapNotNull(Muscles::named).distinct().take(WeekPlan.MOST_MUSCLES)
    override fun format(value: List<String>) = value.joinToString(",")
}

class SetsPref(key: String) : Pref<List<WeekPlan.Sets>>(key, emptyList()) {
    override fun parse(raw: String?) = WeekPlan.parse(raw)
    override fun format(value: List<WeekPlan.Sets>) = WeekPlan.format(value)
}

private fun number(raw: String?): Double? = raw?.trim()?.replace(',', '.')?.toDoubleOrNull()

/** The typed settings. Text-shaped ones with their own parsers (Today layout, Fuel phase…) stay in [Settings]. */
object Prefs {
    val BODYWEIGHT_TARGET = DoublePref(Settings.BODYWEIGHT_TARGET, 98.0)
    val PROTEIN_MIN = IntPref(Settings.PROTEIN_MIN, 160)
    val PROTEIN_MAX = IntPref(Settings.PROTEIN_MAX, 175)
    /** About two a week, conditioning included: strength wants two or more (ACSM position stand, 2026). */
    val MONTHLY_SESSION_TARGET = IntPref(Settings.MONTHLY_SESSION_TARGET, 9)
    val NEAT_WEEKLY_SESSIONS = IntPref(Settings.NEAT_WEEKLY_SESSIONS, 3)
    val NEAT_SESSION_MIN = IntPref(Settings.NEAT_SESSION_MIN, 60)
    /** Walking cadence for estimating NEAT steps (matches NeatSteps.DEFAULT_PER_MIN). */
    val NEAT_STEPS_PER_MIN = IntPref(Settings.NEAT_STEPS_PER_MIN, 100)
    val SLEEP_NEED = DoublePref(Settings.SLEEP_NEED, 8.0)
    val PROGRAM_START = OptionalLongPref(Settings.PROGRAM_START)
    val PROGRAM_REVIEW_WEEKS = OptionalIntPref(Settings.PROGRAM_REVIEW_WEEKS)
    val PROGRAM_REVIEW_SNOOZE = OptionalLongPref(Settings.PROGRAM_REVIEW_SNOOZE)
    val MAIN_LIFTS = IdsPref(Settings.MAIN_LIFTS)
    val PUSH_MUSCLES = MusclesPref(Settings.PUSH_MUSCLES)
    val PUSH_SETS = IntPref(Settings.PUSH_SETS, WeekPlan.TARGET)
    val NEXT_EXTRAS = SetsPref(Settings.NEXT_EXTRAS)
    val ALARM_TIME = TextPref(Settings.ALARM_TIME, "06:30")
    /** Off until you set it: on means Android really is holding an alarm (WakeAlarm.sync). */
    val ALARM_ON = BoolPref(Settings.ALARM_ON, false)
    val ALARM_DAYS = TextPref(Settings.ALARM_DAYS, "1234567")
    val ALARM_WINDOW = IntPref(Settings.ALARM_WINDOW, 30)
    val SNORE_ON = BoolPref(Settings.SNORE_ON, true)
    val MORNING_AFTER_ALARM = BoolPref(Settings.MORNING_AFTER_ALARM, true)
    val FUEL_PROMPT_ON = BoolPref(Settings.FUEL_PROMPT_ON, true)
}

suspend fun <T> TrainingDao.get(p: Pref<T>): T = p.parse(setting(p.key))
suspend fun <T> TrainingDao.put(p: Pref<T>, value: T) = putSetting(Setting(p.key, p.format(value)))
fun <T> TrainingDao.flow(p: Pref<T>): Flow<T> = settingFlow(p.key).map { p.parse(it) }
