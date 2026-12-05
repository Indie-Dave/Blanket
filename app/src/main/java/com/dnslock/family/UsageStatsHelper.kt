package com.dnslock.family

import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager
import android.os.Process
import android.provider.Settings
import java.util.Calendar

/**
 * Reads today's screen time from Android's usage-stats store — the same
 * activity event stream Samsung / Google Digital Wellbeing use for
 * "time used today".
 *
 * An app counts as "in use" while at least one of its activities is resumed
 * and the screen is on, from local midnight to now. This is computed from raw
 * [UsageEvents] (not daily UsageStats buckets, whose boundaries do not line
 * up with local midnight).
 */
object UsageStatsHelper {

    private const val CACHE_TTL_MS = 15_000L

    /**
     * Events from before midnight are replayed so an app that was already open
     * at 00:00 is known to be in front. Only time after midnight is counted.
     */
    private const val LOOKBACK_BEFORE_MIDNIGHT_MS = 3 * 60 * 60 * 1000L

    // Event types by value so hidden / newer ones work on every API level.
    private const val EVENT_ACTIVITY_RESUMED = 1      // == MOVE_TO_FOREGROUND
    private const val EVENT_ACTIVITY_PAUSED = 2       // == MOVE_TO_BACKGROUND
    private const val EVENT_SCREEN_INTERACTIVE = 15
    private const val EVENT_SCREEN_NON_INTERACTIVE = 16
    private const val EVENT_ACTIVITY_STOPPED = 23
    private const val EVENT_ACTIVITY_DESTROYED = 24   // hidden in the SDK
    private const val EVENT_DEVICE_SHUTDOWN = 26
    private const val EVENT_DEVICE_STARTUP = 27

    private class Snapshot(
        val totals: Map<String, Long>,
        /** Packages that were still in front (and being counted) at [takenAt]. */
        val counting: Set<String>,
        val takenAt: Long,
        val dayStart: Long
    )

    @Volatile
    private var snapshot: Snapshot? = null

    fun hasUsageAccess(context: Context): Boolean {
        val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            appOps.unsafeCheckOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        } else {
            @Suppress("DEPRECATION")
            appOps.checkOpNoThrow(
                AppOpsManager.OPSTR_GET_USAGE_STATS,
                Process.myUid(),
                context.packageName
            )
        }
        return mode == AppOpsManager.MODE_ALLOWED
    }

    fun openUsageAccessSettings(context: Context) {
        context.startActivity(
            Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

    /**
     * Today's screen time for [packageName]. Between refreshes, an app that is
     * still in front keeps ticking up (only while the screen is on and
     * unlocked), so a live countdown moves every second without re-reading
     * the whole event log.
     */
    fun getTodayUsageMs(
        context: Context,
        packageName: String,
        forceRefresh: Boolean = false
    ): Long {
        val snap = getSnapshot(context, forceRefresh) ?: return 0L
        val base = snap.totals[packageName] ?: 0L
        if (packageName !in snap.counting || !isScreenOnAndUnlocked(context)) return base
        val sinceSnapshot = (System.currentTimeMillis() - snap.takenAt).coerceIn(0L, CACHE_TTL_MS)
        return base + sinceSnapshot
    }

    fun getTodayUsageMap(context: Context, forceRefresh: Boolean = false): Map<String, Long> =
        getSnapshot(context, forceRefresh)?.totals ?: emptyMap()

    /** Forces the next read to re-query usage events (e.g. after screen on/off). */
    fun invalidateCache() {
        snapshot = null
    }

    private fun getSnapshot(context: Context, forceRefresh: Boolean): Snapshot? {
        if (!hasUsageAccess(context)) return null

        val now = System.currentTimeMillis()
        val dayStart = startOfTodayMs()
        val cached = snapshot
        if (!forceRefresh && cached != null &&
            cached.dayStart == dayStart &&
            now - cached.takenAt in 0 until CACHE_TTL_MS
        ) {
            return cached
        }

        val usm = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            ?: return null
        val fresh = computeUsage(usm, dayStart, now)
        snapshot = fresh
        return fresh
    }

    /**
     * Replays activity events and sums the time each app had a resumed
     * activity while the screen was on, clipped to [dayStart]..[now].
     */
    private fun computeUsage(usm: UsageStatsManager, dayStart: Long, now: Long): Snapshot {
        val totals = HashMap<String, Long>()
        // pkg -> activity classes currently resumed
        val resumed = HashMap<String, HashSet<String>>()
        // pkg -> activity classes paused whose STOPPED has not arrived yet
        val pausedAwaitingStop = HashMap<String, HashSet<String>>()
        // pkg -> start of the span currently being counted
        val countingSince = HashMap<String, Long>()
        var screenOn = true

        fun addTime(pkg: String, from: Long, to: Long) {
            val start = maxOf(from, dayStart)
            val end = minOf(to, now)
            if (end > start) totals[pkg] = (totals[pkg] ?: 0L) + (end - start)
        }

        fun close(pkg: String, at: Long) {
            val started = countingSince.remove(pkg) ?: return
            addTime(pkg, started, at)
        }

        fun open(pkg: String, at: Long) {
            if (screenOn && !countingSince.containsKey(pkg)) countingSince[pkg] = at
        }

        fun resetAll(at: Long) {
            for (pkg in countingSince.keys.toList()) close(pkg, at)
            resumed.clear()
            pausedAwaitingStop.clear()
        }

        val events = try {
            usm.queryEvents(dayStart - LOOKBACK_BEFORE_MIDNIGHT_MS, now)
        } catch (_: Exception) {
            null
        }
        val event = UsageEvents.Event()

        while (events != null && events.hasNextEvent()) {
            events.getNextEvent(event)
            val ts = event.timeStamp
            when (event.eventType) {
                EVENT_ACTIVITY_RESUMED -> {
                    val pkg = event.packageName?.takeIf { it.isNotEmpty() } ?: continue
                    val cls = event.className.orEmpty()
                    resumed.getOrPut(pkg) { HashSet() }.add(cls)
                    open(pkg, ts)
                }

                EVENT_ACTIVITY_PAUSED -> {
                    val pkg = event.packageName?.takeIf { it.isNotEmpty() } ?: continue
                    val cls = event.className
                    val set = resumed[pkg]
                    if (cls == null) {
                        set?.clear()
                    } else {
                        set?.remove(cls)
                        pausedAwaitingStop.getOrPut(pkg) { HashSet() }.add(cls)
                    }
                    if (set.isNullOrEmpty()) {
                        resumed.remove(pkg)
                        close(pkg, ts)
                    }
                }

                EVENT_ACTIVITY_STOPPED,
                EVENT_ACTIVITY_DESTROYED -> {
                    val pkg = event.packageName?.takeIf { it.isNotEmpty() } ?: continue
                    val cls = event.className.orEmpty()
                    // A normal stop follows its own pause, which already ended
                    // the span. It must not end a newer instance of the same
                    // activity that resumed in between.
                    if (pausedAwaitingStop[pkg]?.remove(cls) == true) continue
                    // Stopped/destroyed without a pause (e.g. the app crashed):
                    // treat it as leaving the foreground.
                    val set = resumed[pkg] ?: continue
                    set.remove(cls)
                    if (set.isEmpty()) {
                        resumed.remove(pkg)
                        close(pkg, ts)
                    }
                }

                EVENT_SCREEN_NON_INTERACTIVE -> {
                    for (pkg in countingSince.keys.toList()) close(pkg, ts)
                    screenOn = false
                }

                EVENT_SCREEN_INTERACTIVE -> {
                    screenOn = true
                    for (pkg in resumed.keys) open(pkg, ts)
                }

                EVENT_DEVICE_SHUTDOWN,
                EVENT_DEVICE_STARTUP -> resetAll(ts)
            }
        }

        // Apps still in front right now: count through "now".
        val counting = HashSet(countingSince.keys)
        for ((pkg, started) in countingSince) addTime(pkg, started, now)

        return Snapshot(totals, counting, now, dayStart)
    }

    private fun isScreenOnAndUnlocked(context: Context): Boolean {
        val power = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        if (power != null && !power.isInteractive) return false
        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return keyguard?.isKeyguardLocked != true
    }

    private fun startOfTodayMs(): Long {
        return Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }
}
