package com.dnslock.family

import android.content.Context

/**
 * Settings for the "stop doomscrolling" reminders shown while Instagram or
 * YouTube stays open. On by default. Turning them off or making them rarer
 * goes through [ChangeReflectionDialog].
 */
object DoomscrollReminderManager {

    private const val PREFS_NAME = "doomscroll_reminders"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_INTERVAL_MINUTES = "interval_minutes"

    const val DEFAULT_INTERVAL_MINUTES = 10
    val INTERVAL_OPTIONS_MINUTES = intArrayOf(5, 10, 15, 20, 30)

    /** After this many reminders in one session, the next ones come twice as often. */
    const val ESCALATE_AFTER_REMINDERS = 2
    private const val MIN_ESCALATED_INTERVAL_MINUTES = 3

    fun isTargetPackage(packageName: String): Boolean =
        ShortFormBlockManager.isYoutubePackage(packageName) ||
            ShortFormBlockManager.isInstagramPackage(packageName)

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun getIntervalMinutes(context: Context): Int {
        val stored = prefs(context).getInt(KEY_INTERVAL_MINUTES, DEFAULT_INTERVAL_MINUTES)
        return if (stored in INTERVAL_OPTIONS_MINUTES) stored else DEFAULT_INTERVAL_MINUTES
    }

    fun setIntervalMinutes(context: Context, minutes: Int) {
        prefs(context).edit().putInt(KEY_INTERVAL_MINUTES, minutes).apply()
    }

    /** Scrolling time before the reminder after [remindersShown] earlier ones in this session. */
    fun nextGapMs(context: Context, remindersShown: Int): Long {
        val interval = getIntervalMinutes(context)
        val minutes = if (remindersShown >= ESCALATE_AFTER_REMINDERS) {
            (interval / 2).coerceAtLeast(MIN_ESCALATED_INTERVAL_MINUTES)
        } else {
            interval
        }
        return minutes * 60_000L
    }

    /** Seconds the "Keep scrolling" button stays locked; grows with every reminder. */
    fun continueLockSeconds(reminderNumber: Int): Int = (reminderNumber * 5).coerceIn(5, 20)

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
