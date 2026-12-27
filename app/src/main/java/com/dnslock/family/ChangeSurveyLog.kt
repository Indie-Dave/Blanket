package com.dnslock.family

import android.content.Context
import androidx.annotation.StringRes
import org.json.JSONArray
import org.json.JSONObject

/** Saved answers of [ChangeReflectionDialog], oldest first. */
object ChangeSurveyLog {

    private const val PREFS_NAME = "change_survey"
    private const val KEY_ENTRIES_JSON = "entries_json"
    private const val MAX_ENTRIES = 100

    /** Names are stored; do not rename the constants. */
    enum class Reason(@StringRes val labelRes: Int) {
        NEED(R.string.reflection_why_need),
        RELAX(R.string.reflection_why_relax),
        BORED(R.string.reflection_why_bored),
        MORE(R.string.reflection_why_more)
    }

    /** Names are stored; do not rename the constants. */
    enum class Tomorrow(@StringRes val labelRes: Int) {
        YES(R.string.reflection_tomorrow_yes),
        UNSURE(R.string.reflection_tomorrow_unsure),
        NO(R.string.reflection_tomorrow_no)
    }

    data class Entry(
        val timeMs: Long,
        val change: String,
        val reason: Reason,
        val tomorrow: Tomorrow
    )

    fun add(context: Context, entry: Entry) {
        val json = JSONArray()
        (getAll(context) + entry).takeLast(MAX_ENTRIES).forEach {
            json.put(
                JSONObject()
                    .put("time", it.timeMs)
                    .put("change", it.change)
                    .put("reason", it.reason.name)
                    .put("tomorrow", it.tomorrow.name)
            )
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ENTRIES_JSON, json.toString())
            .apply()
    }

    fun getAll(context: Context): List<Entry> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ENTRIES_JSON, null) ?: return emptyList()
        return try {
            val json = JSONArray(raw)
            (0 until json.length()).map { i ->
                val obj = json.getJSONObject(i)
                Entry(
                    timeMs = obj.getLong("time"),
                    change = obj.getString("change"),
                    reason = Reason.valueOf(obj.getString("reason")),
                    tomorrow = Tomorrow.valueOf(obj.getString("tomorrow"))
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}
