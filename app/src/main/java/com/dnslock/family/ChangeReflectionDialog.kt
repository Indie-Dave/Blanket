package com.dnslock.family

import android.app.Activity
import android.view.View
import android.widget.RadioGroup
import android.widget.TextView
import androidx.appcompat.app.AlertDialog

/**
 * Quick survey shown before a change that gives more screen time: raising or
 * removing an app timer, shrinking blocked times, and turning off / thinning
 * out doomscroll reminders. Two tap-only questions, no typing and no wait.
 * Confirmed answers are saved in [ChangeSurveyLog]. Answers that point to
 * doomscrolling show a warning but do not prevent the change.
 */
object ChangeReflectionDialog {

    fun show(
        activity: Activity,
        changeSummary: String,
        onConfirmed: () -> Unit,
        onCancelled: () -> Unit = {}
    ) {
        val view = activity.layoutInflater.inflate(R.layout.dialog_change_reflection, null)
        val whyGroup = view.findViewById<RadioGroup>(R.id.reflectionWhyGroup)
        val tomorrowGroup = view.findViewById<RadioGroup>(R.id.reflectionTomorrowGroup)
        val warning = view.findViewById<TextView>(R.id.reflectionWarning)
        view.findViewById<TextView>(R.id.reflectionChangeSummary).text = changeSummary

        fun reason(): ChangeSurveyLog.Reason? = when (whyGroup.checkedRadioButtonId) {
            R.id.reflectionWhyNeed -> ChangeSurveyLog.Reason.NEED
            R.id.reflectionWhyRelax -> ChangeSurveyLog.Reason.RELAX
            R.id.reflectionWhyBored -> ChangeSurveyLog.Reason.BORED
            R.id.reflectionWhyMore -> ChangeSurveyLog.Reason.MORE
            else -> null
        }

        fun tomorrow(): ChangeSurveyLog.Tomorrow? = when (tomorrowGroup.checkedRadioButtonId) {
            R.id.reflectionTomorrowYes -> ChangeSurveyLog.Tomorrow.YES
            R.id.reflectionTomorrowUnsure -> ChangeSurveyLog.Tomorrow.UNSURE
            R.id.reflectionTomorrowNo -> ChangeSurveyLog.Tomorrow.NO
            else -> null
        }

        var confirmed = false
        val dialog = AlertDialog.Builder(activity)
            .setTitle(R.string.reflection_title)
            .setView(view)
            .setPositiveButton(R.string.reflection_confirm) { _, _ ->
                val reason = reason() ?: return@setPositiveButton
                val tomorrow = tomorrow() ?: return@setPositiveButton
                confirmed = true
                ChangeSurveyLog.add(
                    activity,
                    ChangeSurveyLog.Entry(System.currentTimeMillis(), changeSummary, reason, tomorrow)
                )
                onConfirmed()
            }
            .setNegativeButton(R.string.reflection_cancel, null)
            .create()

        fun refresh() {
            val reason = reason()
            val tomorrow = tomorrow()
            val soundsLikeDoomscrolling = reason == ChangeSurveyLog.Reason.BORED ||
                reason == ChangeSurveyLog.Reason.MORE ||
                tomorrow == ChangeSurveyLog.Tomorrow.UNSURE ||
                tomorrow == ChangeSurveyLog.Tomorrow.NO
            warning.visibility = if (soundsLikeDoomscrolling) View.VISIBLE else View.GONE
            dialog.getButton(AlertDialog.BUTTON_POSITIVE)?.isEnabled =
                reason != null && tomorrow != null
        }

        whyGroup.setOnCheckedChangeListener { _, _ -> refresh() }
        tomorrowGroup.setOnCheckedChangeListener { _, _ -> refresh() }
        dialog.setOnShowListener { refresh() }
        dialog.setOnDismissListener { if (!confirmed) onCancelled() }
        dialog.show()
    }
}
