package com.dnslock.family

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/**
 * Question form shown before a change that gives the user more screen time
 * (raising or removing an app timer, shrinking blocked times, turning off
 * doomscroll reminders). It does not forbid the change; it adds friction:
 * four questions, a typed confirmation, and a short wait. Answers that point
 * to doomscrolling ("I'm bored", "probably regret it") double the wait.
 */
object ChangeReflectionDialog {

    private const val BASE_WAIT_MS = 15_000L
    private const val DOOMSCROLL_WAIT_MS = 30_000L
    private const val MIN_PLAN_LENGTH = 10
    private const val TICK_MS = 250L

    fun show(
        activity: Activity,
        changeSummary: String,
        onConfirmed: () -> Unit,
        onCancelled: () -> Unit = {}
    ) {
        val view = activity.layoutInflater.inflate(R.layout.dialog_change_reflection, null)
        val summary = view.findViewById<TextView>(R.id.reflectionChangeSummary)
        val whyGroup = view.findViewById<RadioGroup>(R.id.reflectionWhyGroup)
        val planInput = view.findViewById<EditText>(R.id.reflectionPlanInput)
        val tomorrowGroup = view.findViewById<RadioGroup>(R.id.reflectionTomorrowGroup)
        val phraseLabel = view.findViewById<TextView>(R.id.reflectionPhraseLabel)
        val phraseInput = view.findViewById<EditText>(R.id.reflectionPhraseInput)
        val warning = view.findViewById<TextView>(R.id.reflectionWarning)

        val phrase = activity.getString(R.string.reflection_phrase)
        summary.text = changeSummary
        phraseLabel.text = activity.getString(R.string.reflection_q_phrase, phrase)

        val handler = Handler(Looper.getMainLooper())
        val openedAt = System.currentTimeMillis()
        var confirmed = false

        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.reflection_title)
            .setView(view)
            .setPositiveButton(R.string.reflection_confirm, null)
            .setNegativeButton(R.string.reflection_cancel, null)
            .setCancelable(true)
            .create()

        fun soundsLikeDoomscrolling(): Boolean {
            val why = whyGroup.checkedRadioButtonId
            val tomorrow = tomorrowGroup.checkedRadioButtonId
            return why == R.id.reflectionWhyBored ||
                why == R.id.reflectionWhyMore ||
                tomorrow == R.id.reflectionTomorrowUnsure ||
                tomorrow == R.id.reflectionTomorrowNo
        }

        fun answersComplete(): Boolean {
            val plan = planInput.text?.toString()?.trim().orEmpty()
            val typed = phraseInput.text?.toString()?.trim().orEmpty()
            return whyGroup.checkedRadioButtonId != -1 &&
                tomorrowGroup.checkedRadioButtonId != -1 &&
                plan.length >= MIN_PLAN_LENGTH &&
                typed.equals(phrase, ignoreCase = true)
        }

        fun remainingWaitMs(): Long {
            val wait = if (soundsLikeDoomscrolling()) DOOMSCROLL_WAIT_MS else BASE_WAIT_MS
            return (openedAt + wait - System.currentTimeMillis()).coerceAtLeast(0L)
        }

        fun refresh() {
            val button: Button = dialog.getButton(AlertDialog.BUTTON_POSITIVE) ?: return
            warning.visibility = if (soundsLikeDoomscrolling()) android.view.View.VISIBLE else android.view.View.GONE
            val waitMs = remainingWaitMs()
            button.isEnabled = waitMs == 0L && answersComplete()
            button.text = if (waitMs > 0L) {
                activity.getString(R.string.reflection_confirm_wait, ((waitMs + 999L) / 1_000L).toInt())
            } else {
                activity.getString(R.string.reflection_confirm)
            }
        }

        val ticker = object : Runnable {
            override fun run() {
                if (!dialog.isShowing) return
                refresh()
                handler.postDelayed(this, TICK_MS)
            }
        }

        val watcher = object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = refresh()
        }
        planInput.addTextChangedListener(watcher)
        phraseInput.addTextChangedListener(watcher)
        whyGroup.setOnCheckedChangeListener { _, _ -> refresh() }
        tomorrowGroup.setOnCheckedChangeListener { _, _ -> refresh() }

        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                if (remainingWaitMs() > 0L || !answersComplete()) return@setOnClickListener
                confirmed = true
                dialog.dismiss()
                onConfirmed()
            }
            refresh()
            handler.postDelayed(ticker, TICK_MS)
        }
        dialog.setOnDismissListener {
            handler.removeCallbacks(ticker)
            if (!confirmed) onCancelled()
        }
        dialog.show()
    }
}
