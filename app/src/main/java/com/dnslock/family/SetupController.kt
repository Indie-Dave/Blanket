package com.dnslock.family

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.StringRes
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity

/**
 * The one-tap filter DNS controls and the guided "Quick setup" card on the main
 * screen.
 *
 * Setup walks through the steps Android insists the user confirms personally
 * (password, accessibility switch, battery exemption); everything else, including
 * the Private DNS setting, Blanket does itself. After each step the next one opens
 * automatically when the user comes back; backing out pauses the run.
 */
class SetupController(
    private val activity: AppCompatActivity,
    private val onStateChanged: () -> Unit
) {

    private enum class Step(@StringRes val labelRes: Int) {
        PASSWORD(R.string.setup_step_password),
        ACCESSIBILITY(R.string.setup_step_accessibility),
        FILTER_DNS(R.string.setup_step_dns),
        BATTERY(R.string.setup_step_battery)
    }

    private companion object {
        const val PREFS_NAME = "quick_setup"
        const val KEY_AUTO_STARTED = "auto_started"
        const val NEXT_STEP_DELAY_MS = 450L

        // Process-wide so a recreated activity continues the same run.
        var running = false
        var launchedStep: Step? = null
    }

    private val setupCard: View = activity.findViewById(R.id.setupCard)
    private val setupStepsText: TextView = activity.findViewById(R.id.setupStepsText)
    private val setupContinueButton: Button = activity.findViewById(R.id.setupContinueButton)
    private val dnsProviderText: TextView = activity.findViewById(R.id.dnsProviderText)
    private val setFilterDnsButton: Button = activity.findViewById(R.id.setFilterDnsButton)
    private val changeFilterProviderButton: Button =
        activity.findViewById(R.id.changeFilterProviderButton)

    init {
        setupContinueButton.setOnClickListener { runNextStep() }
        setFilterDnsButton.setOnClickListener { startFilterDnsSetup() }
        changeFilterProviderButton.setOnClickListener { showProviderPicker() }
    }

    /** Call from onResume once the screen is unlocked. */
    fun onResumed() {
        refresh()

        val prefs = activity.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_AUTO_STARTED, false)) {
            prefs.edit().putBoolean(KEY_AUTO_STARTED, true).apply()
            if (!isComplete()) {
                // First launch: start right away, nothing to look for.
                scheduleNextStep()
                return
            }
        }

        if (!running) return
        val step = launchedStep
        if (step == null || isDone(step)) {
            launchedStep = null
            scheduleNextStep()
        } else {
            // The user came back without finishing the step: pause, keep the card.
            running = false
            launchedStep = null
            refresh()
        }
    }

    fun refresh() {
        val provider = DnsPolicyManager.getProvider(activity)
        dnsProviderText.text = activity.getString(
            R.string.filter_provider_status,
            DnsPolicyManager.providerLabel(activity, provider),
            provider.host
        )
        setFilterDnsButton.visibility =
            if (DnsPolicyManager.isFilterDnsSet(activity)) View.GONE else View.VISIBLE

        if (isComplete()) {
            setupCard.visibility = View.GONE
            return
        }
        setupCard.visibility = View.VISIBLE
        setupStepsText.text = Step.values().joinToString("\n") { step ->
            activity.getString(
                if (isDone(step)) R.string.setup_step_done else R.string.setup_step_todo,
                activity.getString(step.labelRes)
            )
        }
        val anyDone = Step.values().any { isDone(it) }
        setupContinueButton.text = activity.getString(
            if (anyDone) R.string.setup_continue else R.string.setup_start
        )
    }

    /**
     * One tap: writes Private DNS directly with the adb grant, otherwise lets the
     * accessibility service fill in the system Private DNS screen.
     */
    fun startFilterDnsSetup() {
        when (DnsAutoSetup.start(activity)) {
            DnsAutoSetup.StartResult.ALREADY_SET -> {
                toast(activity.getString(R.string.dns_setup_already))
                afterInstantDnsResult()
            }
            DnsAutoSetup.StartResult.SET_DIRECTLY -> {
                toast(activity.getString(R.string.dns_setup_done, DnsPolicyManager.targetHost(activity)))
                afterInstantDnsResult()
            }
            DnsAutoSetup.StartResult.STARTED -> {
                toast(activity.getString(R.string.dns_setup_started))
            }
            DnsAutoSetup.StartResult.NEEDS_ACCESSIBILITY -> {
                toast(activity.getString(R.string.dns_setup_needs_accessibility), long = true)
                if (running) launchedStep = Step.ACCESSIBILITY
                openAccessibilitySettings()
            }
        }
    }

    private fun afterInstantDnsResult() {
        onStateChanged()
        refresh()
        if (running && launchedStep == Step.FILTER_DNS) {
            launchedStep = null
            scheduleNextStep()
        }
    }

    private fun showProviderPicker() {
        val providers = DnsPolicyManager.FilterProvider.values()
        val current = DnsPolicyManager.getProvider(activity)
        val labels = providers.map {
            "${DnsPolicyManager.providerLabel(activity, it)}\n${it.host}"
        }.toTypedArray()

        AlertDialog.Builder(activity)
            .setTitle(R.string.filter_provider_title)
            .setSingleChoiceItems(labels, providers.indexOf(current)) { dialog, which ->
                dialog.dismiss()
                val chosen = providers[which]
                if (chosen == current) return@setSingleChoiceItems

                val apply = {
                    DnsPolicyManager.setProvider(activity, chosen)
                    toast(
                        activity.getString(
                            R.string.filter_provider_changed,
                            DnsPolicyManager.providerLabel(activity, chosen)
                        )
                    )
                    onStateChanged()
                    refresh()
                    startFilterDnsSetup()
                }
                // While a filter is active, switching briefly lifts the DNS screen
                // lock (until the new one is set), so it needs the password.
                if (PasswordManager.isPasswordSet(activity) &&
                    DnsPolicyManager.isAnyFilterDnsSet(activity)
                ) {
                    PasswordDialog.showVerify(
                        activity,
                        activity.getString(R.string.enter_password_title),
                        onSuccess = apply
                    )
                } else {
                    apply()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun scheduleNextStep() {
        running = true
        setupCard.postDelayed({
            if (!activity.isFinishing && !activity.isDestroyed) runNextStep()
        }, NEXT_STEP_DELAY_MS)
    }

    private fun runNextStep() {
        refresh()
        val next = Step.values().firstOrNull { !isDone(it) }
        if (next == null) {
            if (running) toast(activity.getString(R.string.setup_complete), long = true)
            running = false
            launchedStep = null
            onStateChanged()
            refresh()
            return
        }

        running = true
        launchedStep = next
        when (next) {
            Step.PASSWORD -> PasswordDialog.showNewPasswordEntry(activity) {
                onStateChanged()
                launchedStep = null
                scheduleNextStep()
            }
            Step.ACCESSIBILITY -> {
                toast(activity.getString(R.string.setup_hint_accessibility), long = true)
                openAccessibilitySettings()
            }
            Step.FILTER_DNS -> startFilterDnsSetup()
            Step.BATTERY -> BatteryOptimizationHelper.requestExemption(activity)
        }
    }

    /** Opens Blanket's own row in Accessibility settings where Android allows it. */
    private fun openAccessibilitySettings() {
        val component = ComponentName(activity, DnsLockAccessibilityService::class.java)
        val intents = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                add(
                    Intent(ACTION_ACCESSIBILITY_DETAILS_SETTINGS)
                        .putExtra(Intent.EXTRA_COMPONENT_NAME, component.flattenToString())
                )
            }
            add(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }
        for (intent in intents) {
            try {
                activity.startActivity(intent)
                return
            } catch (_: Exception) {
            }
        }
    }

    private fun isDone(step: Step): Boolean = when (step) {
        Step.PASSWORD -> PasswordManager.isPasswordSet(activity)
        Step.ACCESSIBILITY -> AccessibilityHelper.isServiceEnabled(activity)
        Step.FILTER_DNS -> DnsPolicyManager.isFilterDnsSet(activity)
        Step.BATTERY -> BatteryOptimizationHelper.isIgnoringOptimizations(activity)
    }

    private fun isComplete(): Boolean = Step.values().all { isDone(it) }

    private fun toast(message: String, long: Boolean = false) {
        Toast.makeText(activity, message, if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()
    }
}

private const val ACTION_ACCESSIBILITY_DETAILS_SETTINGS =
    "android.settings.ACCESSIBILITY_DETAILS_SETTINGS"
