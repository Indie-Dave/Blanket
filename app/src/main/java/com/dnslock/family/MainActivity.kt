package com.dnslock.family

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButtonToggleGroup
import com.google.android.material.switchmaterial.SwitchMaterial
import java.text.DateFormat
import java.util.Date

class MainActivity : AppCompatActivity() {

    private lateinit var dnsResultText: TextView
    private lateinit var dnsStatusDot: View
    private lateinit var accessibilityStatusText: TextView
    private lateinit var batteryStatusText: TextView
    private lateinit var blockListsHeader: View
    private lateinit var blockListsChevron: TextView
    private lateinit var blockListsDropdownContent: View
    private lateinit var blockListTabs: MaterialButtonToggleGroup
    private lateinit var blockListAppsPanel: View
    private lateinit var blockListSitesPanel: View
    private lateinit var blockListKeywordsPanel: View
    private lateinit var blockListPermanentPanel: View
    private lateinit var blockedAppNameInput: EditText
    private lateinit var blockedAppsEmptyText: TextView
    private lateinit var blockedAppsListContainer: LinearLayout
    private lateinit var blockedSiteInput: EditText
    private lateinit var blockedSitesEmptyText: TextView
    private lateinit var blockedSitesListContainer: LinearLayout
    private lateinit var blockedKeywordInput: EditText
    private lateinit var blockedKeywordsEmptyText: TextView
    private lateinit var blockedKeywordsListContainer: LinearLayout
    private var blockListsExpanded = false
    private lateinit var passwordStatusText: TextView
    private lateinit var setPasswordButton: Button
    private lateinit var resetPasswordButton: Button
    private lateinit var dnsScreenLockSwitch: SwitchMaterial
    private lateinit var dnsLockStatusText: TextView
    private lateinit var unlockDnsButton: Button
    private lateinit var appTimersStatusText: TextView
    private lateinit var youtubeShortsSwitch: SwitchMaterial
    private lateinit var instagramReelsSwitch: SwitchMaterial
    private lateinit var doomscrollRemindersSwitch: SwitchMaterial
    private lateinit var doomscrollIntervalButton: Button
    private lateinit var lockedAlbumNameInput: EditText
    private lateinit var lockedAlbumsEmptyText: TextView
    private lateinit var lockedAlbumsListContainer: LinearLayout
    private lateinit var hardDnsStatusText: TextView
    private lateinit var hardDnsBrowsersText: TextView
    private lateinit var hardDnsGrantText: TextView
    private lateinit var hardDnsBlockButton: Button
    private lateinit var hardDnsSummaryText: TextView
    private lateinit var setup: SetupController
    private lateinit var permanentBlocks: PermanentBlocksController
    private var showBrowserCheckSummary = false

    private var suppressDnsSwitchCallback = false
    private var suppressShortFormSwitchCallback = false
    private var suppressDoomscrollSwitchCallback = false
    private var wasStopped = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        dnsResultText = findViewById(R.id.dnsResultText)
        dnsStatusDot = findViewById(R.id.dnsStatusDot)
        accessibilityStatusText = findViewById(R.id.accessibilityStatusText)
        batteryStatusText = findViewById(R.id.batteryStatusText)
        blockListsHeader = findViewById(R.id.blockListsHeader)
        blockListsChevron = findViewById(R.id.blockListsChevron)
        blockListsDropdownContent = findViewById(R.id.blockListsDropdownContent)
        blockListTabs = findViewById(R.id.blockListTabs)
        blockListAppsPanel = findViewById(R.id.blockListAppsPanel)
        blockListSitesPanel = findViewById(R.id.blockListSitesPanel)
        blockListKeywordsPanel = findViewById(R.id.blockListKeywordsPanel)
        blockListPermanentPanel = findViewById(R.id.blockListPermanentPanel)
        blockedAppNameInput = findViewById(R.id.blockedAppNameInput)
        blockedAppsEmptyText = findViewById(R.id.blockedAppsEmptyText)
        blockedAppsListContainer = findViewById(R.id.blockedAppsListContainer)
        blockedSiteInput = findViewById(R.id.blockedSiteInput)
        blockedSitesEmptyText = findViewById(R.id.blockedSitesEmptyText)
        blockedSitesListContainer = findViewById(R.id.blockedSitesListContainer)
        blockedKeywordInput = findViewById(R.id.blockedKeywordInput)
        blockedKeywordsEmptyText = findViewById(R.id.blockedKeywordsEmptyText)
        blockedKeywordsListContainer = findViewById(R.id.blockedKeywordsListContainer)
        passwordStatusText = findViewById(R.id.passwordStatusText)
        setPasswordButton = findViewById(R.id.setPasswordButton)
        resetPasswordButton = findViewById(R.id.resetPasswordButton)
        dnsScreenLockSwitch = findViewById(R.id.dnsScreenLockSwitch)
        dnsLockStatusText = findViewById(R.id.dnsLockStatusText)
        unlockDnsButton = findViewById(R.id.unlockDnsButton)
        appTimersStatusText = findViewById(R.id.appTimersStatusText)
        youtubeShortsSwitch = findViewById(R.id.youtubeShortsSwitch)
        instagramReelsSwitch = findViewById(R.id.instagramReelsSwitch)
        doomscrollRemindersSwitch = findViewById(R.id.doomscrollRemindersSwitch)
        doomscrollIntervalButton = findViewById(R.id.doomscrollIntervalButton)
        lockedAlbumNameInput = findViewById(R.id.lockedAlbumNameInput)
        lockedAlbumsEmptyText = findViewById(R.id.lockedAlbumsEmptyText)
        lockedAlbumsListContainer = findViewById(R.id.lockedAlbumsListContainer)
        hardDnsStatusText = findViewById(R.id.hardDnsStatusText)
        hardDnsBrowsersText = findViewById(R.id.hardDnsBrowsersText)
        hardDnsGrantText = findViewById(R.id.hardDnsGrantText)
        hardDnsBlockButton = findViewById(R.id.hardDnsBlockButton)
        hardDnsSummaryText = findViewById(R.id.hardDnsSummaryText)
        setup = SetupController(this) {
            refreshStatus()
            refreshPasswordAndDnsStatus()
            refreshHardDnsStatus()
        }
        permanentBlocks = PermanentBlocksController(this)
        hardDnsBlockButton.setOnClickListener { onHardDnsBlockClicked() }
        showBrowserCheckSummary =
            intent?.getBooleanExtra(BrowserDnsCheck.EXTRA_CHECK_FINISHED, false) == true

        findViewById<Button>(R.id.openAccessibilityButton).setOnClickListener {
            onOpenAccessibilitySettingsClicked()
        }

        findViewById<Button>(R.id.openAppTimersButton).setOnClickListener {
            startActivity(Intent(this, AppTimersActivity::class.java))
        }

        findViewById<Button>(R.id.addBlockedAppButton).setOnClickListener {
            addBlockedApp()
        }

        findViewById<Button>(R.id.addBlockedSiteButton).setOnClickListener {
            addBlockedSite()
        }

        findViewById<Button>(R.id.addBlockedKeywordButton).setOnClickListener {
            addBlockedKeyword()
        }

        findViewById<Button>(R.id.addLockedAlbumButton).setOnClickListener {
            addLockedAlbum()
        }

        blockListsHeader.setOnClickListener {
            setBlockListsExpanded(!blockListsExpanded)
        }

        blockListTabs.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (isChecked) showBlockListTab(checkedId)
        }

        setBlockListsExpanded(false)
        showBlockListTab(R.id.blockListTabApps)

        findViewById<Button>(R.id.disableBatteryOptimizationButton).setOnClickListener {
            BatteryOptimizationHelper.requestExemption(this)
        }

        setPasswordButton.setOnClickListener {
            PasswordDialog.showSetPassword(this) { refreshPasswordAndDnsStatus() }
        }

        resetPasswordButton.setOnClickListener {
            DeviceAuth.confirmIdentity(
                this,
                getString(R.string.reset_password_prompt_title),
                getString(R.string.reset_password_prompt_subtitle)
            ) {
                PasswordDialog.showNewPasswordEntry(this) { refreshPasswordAndDnsStatus() }
            }
        }

        dnsScreenLockSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (suppressDnsSwitchCallback) return@setOnCheckedChangeListener
            onDnsScreenLockToggled(isChecked)
        }

        unlockDnsButton.setOnClickListener {
            onUnlockDnsClicked()
        }

        youtubeShortsSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (suppressShortFormSwitchCallback) return@setOnCheckedChangeListener
            ShortFormBlockManager.setYoutubeShortsBlocked(this, isChecked)
        }

        instagramReelsSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (suppressShortFormSwitchCallback) return@setOnCheckedChangeListener
            ShortFormBlockManager.setInstagramReelsBlocked(this, isChecked)
        }

        doomscrollRemindersSwitch.setOnCheckedChangeListener { _, isChecked ->
            if (suppressDoomscrollSwitchCallback) return@setOnCheckedChangeListener
            onDoomscrollRemindersToggled(isChecked)
        }

        doomscrollIntervalButton.setOnClickListener { showDoomscrollIntervalPicker() }

        InstalledAppsCache.preload(this)
        DeviceAuth.hideUntilUnlocked(this)
    }

    private fun setBlockListsExpanded(expanded: Boolean) {
        blockListsExpanded = expanded
        blockListsDropdownContent.visibility = if (expanded) View.VISIBLE else View.GONE
        blockListsChevron.text = if (expanded) "▼" else "▶"
        blockListsHeader.contentDescription = getString(
            if (expanded) R.string.block_lists_collapse else R.string.block_lists_expand
        )
    }

    private fun showBlockListTab(checkedId: Int) {
        blockListAppsPanel.visibility =
            if (checkedId == R.id.blockListTabApps) View.VISIBLE else View.GONE
        blockListSitesPanel.visibility =
            if (checkedId == R.id.blockListTabWebsites) View.VISIBLE else View.GONE
        blockListKeywordsPanel.visibility =
            if (checkedId == R.id.blockListTabKeywords) View.VISIBLE else View.GONE
        blockListPermanentPanel.visibility =
            if (checkedId == R.id.blockListTabPermanent) View.VISIBLE else View.GONE
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(BrowserDnsCheck.EXTRA_CHECK_FINISHED, false)) {
            showBrowserCheckSummary = true
        }
    }

    override fun onStop() {
        super.onStop()
        wasStopped = true
    }

    override fun onResume() {
        super.onResume()
        if (wasStopped) {
            setBlockListsExpanded(false)
            PasswordManager.lockAccessibility(this)
            wasStopped = false
        }
        DeviceAuth.requireUnlock(this) {
            refreshStatus()
            refreshAppTimersStatus()
            refreshBlockedAppsList()
            refreshBlockedSitesList()
            refreshBlockedKeywordsList()
            permanentBlocks.refresh()
            refreshLockedAlbumsList()
            refreshPasswordAndDnsStatus()
            refreshShortFormSwitches()
            refreshDoomscrollSettings()
            refreshHardDnsStatus()
            if (showBrowserCheckSummary) {
                showBrowserCheckSummary = false
                showBrowserCheckSummaryDialog()
            }
            setup.onResumed()
        }
    }

    /**
     * The service guards its own row in system Accessibility settings, so opening
     * that screen while protection is running needs the password first.
     */
    private fun onOpenAccessibilitySettingsClicked() {
        if (HardDnsBlockManager.isEnabled(this) && AccessibilityHelper.isServiceEnabled(this)) {
            Toast.makeText(this, R.string.hard_dns_accessibility_locked, Toast.LENGTH_SHORT).show()
            return
        }

        val guarded = PasswordManager.isPasswordSet(this) && AccessibilityHelper.isServiceEnabled(this)
        if (!guarded) {
            openAccessibilitySettings()
            return
        }

        PasswordDialog.showVerify(this, getString(R.string.enter_password_title), onSuccess = {
            openAccessibilitySettings()
        })
    }

    private fun openAccessibilitySettings() {
        // Grant a short window so the guard doesn't bounce the user straight back out.
        PasswordManager.unlockAccessibility(this)
        startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    private fun onDnsScreenLockToggled(enable: Boolean) {
        if (enable) {
            PasswordManager.setDnsScreenLockEnabled(this, true)
            refreshPasswordAndDnsStatus()
            return
        }

        if (!PasswordManager.isPasswordSet(this)) {
            revertDnsSwitch(true)
            Toast.makeText(this, R.string.password_required, Toast.LENGTH_SHORT).show()
            return
        }

        PasswordDialog.showVerify(
            this,
            getString(R.string.enter_password_title),
            onSuccess = {
                PasswordManager.setDnsScreenLockEnabled(this, false)
                refreshPasswordAndDnsStatus()
            },
            onCancel = { revertDnsSwitch(true) }
        )
    }

    private fun onUnlockDnsClicked() {
        if (!PasswordManager.isDnsScreenLockEnabled(this)) return

        if (PasswordManager.isDnsUnlocked(this)) {
            PasswordManager.lockDns(this)
            refreshPasswordAndDnsStatus()
            return
        }

        if (!PasswordManager.isPasswordSet(this)) {
            Toast.makeText(this, R.string.password_required, Toast.LENGTH_SHORT).show()
            return
        }

        PasswordDialog.showVerify(this, getString(R.string.enter_password_title), onSuccess = {
            PasswordManager.unlockDns(this)
            refreshPasswordAndDnsStatus()
        })
    }

    private fun revertDnsSwitch(checked: Boolean) {
        suppressDnsSwitchCallback = true
        dnsScreenLockSwitch.isChecked = checked
        suppressDnsSwitchCallback = false
    }

    private fun refreshShortFormSwitches() {
        suppressShortFormSwitchCallback = true
        youtubeShortsSwitch.isChecked = ShortFormBlockManager.isYoutubeShortsBlocked(this)
        instagramReelsSwitch.isChecked = ShortFormBlockManager.isInstagramReelsBlocked(this)
        suppressShortFormSwitchCallback = false
    }

    private fun refreshDoomscrollSettings() {
        val enabled = DoomscrollReminderManager.isEnabled(this)
        suppressDoomscrollSwitchCallback = true
        doomscrollRemindersSwitch.isChecked = enabled
        suppressDoomscrollSwitchCallback = false
        doomscrollIntervalButton.isEnabled = enabled
        doomscrollIntervalButton.text = getString(
            R.string.doomscroll_interval_button,
            DoomscrollReminderManager.getIntervalMinutes(this)
        )
    }

    private fun onDoomscrollRemindersToggled(enabled: Boolean) {
        if (enabled) {
            DoomscrollReminderManager.setEnabled(this, true)
            refreshDoomscrollSettings()
            return
        }
        // Turning reminders off makes doomscrolling easier: ask first.
        ChangeReflectionDialog.show(
            activity = this,
            changeSummary = getString(R.string.doomscroll_reflection_disable),
            onConfirmed = {
                DoomscrollReminderManager.setEnabled(this, false)
                refreshDoomscrollSettings()
            },
            onCancelled = { refreshDoomscrollSettings() }
        )
    }

    private fun showDoomscrollIntervalPicker() {
        val options = DoomscrollReminderManager.INTERVAL_OPTIONS_MINUTES
        val current = DoomscrollReminderManager.getIntervalMinutes(this)
        val labels = options.map { getString(R.string.doomscroll_interval_option, it) }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle(R.string.doomscroll_interval_title)
            .setSingleChoiceItems(labels, options.indexOf(current)) { dialog, which ->
                dialog.dismiss()
                val chosen = options[which]
                if (chosen == current) return@setSingleChoiceItems
                val apply = {
                    DoomscrollReminderManager.setIntervalMinutes(this, chosen)
                    refreshDoomscrollSettings()
                }
                if (chosen > current) {
                    // Rarer reminders = more uninterrupted scrolling: ask first.
                    ChangeReflectionDialog.show(
                        activity = this,
                        changeSummary = getString(
                            R.string.doomscroll_reflection_interval, current, chosen
                        ),
                        onConfirmed = apply
                    )
                } else {
                    apply()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun refreshPasswordAndDnsStatus() {
        val passwordSet = PasswordManager.isPasswordSet(this)
        passwordStatusText.text = if (passwordSet) {
            getString(R.string.password_status_set)
        } else {
            getString(R.string.password_status_not_set)
        }
        setPasswordButton.text = if (passwordSet) {
            getString(R.string.change_password)
        } else {
            getString(R.string.set_password)
        }
        resetPasswordButton.visibility = if (passwordSet) View.VISIBLE else View.GONE

        val dnsLockEnabled = PasswordManager.isDnsScreenLockEnabled(this)
        revertDnsSwitch(dnsLockEnabled)

        val hardLocked = HardDnsBlockManager.isEnabled(this)
        dnsScreenLockSwitch.isEnabled = !hardLocked
        if (hardLocked) {
            dnsLockStatusText.text = getString(R.string.hard_dns_screen_lock_status)
            unlockDnsButton.visibility = View.GONE
            return
        }

        if (!dnsLockEnabled) {
            dnsLockStatusText.text = getString(R.string.dns_unlock_disabled)
            unlockDnsButton.visibility = View.GONE
            return
        }

        unlockDnsButton.visibility = View.VISIBLE
        if (PasswordManager.isDnsUnlocked(this)) {
            val until = DateFormat.getTimeInstance(DateFormat.SHORT).format(
                Date(PasswordManager.getDnsUnlockUntil(this))
            )
            dnsLockStatusText.text = getString(R.string.dns_unlocked_status, until)
            unlockDnsButton.text = getString(R.string.lock_dns_block)
        } else {
            dnsLockStatusText.text = getString(R.string.dns_locked_status)
            unlockDnsButton.text = getString(R.string.unlock_dns_block)
        }
    }

    private fun onHardDnsBlockClicked() {
        if (HardDnsBlockManager.isEnabled(this)) {
            startBrowserCheck()
            return
        }

        if (!AccessibilityHelper.isServiceEnabled(this)) {
            Toast.makeText(this, R.string.hard_dns_needs_accessibility, Toast.LENGTH_LONG).show()
            return
        }

        if (!DnsPolicyManager.setFilterDns(this)) {
            AlertDialog.Builder(this)
                .setTitle(R.string.hard_dns_needs_dns_title)
                .setMessage(
                    getString(
                        R.string.hard_dns_needs_dns_message,
                        DnsPolicyManager.targetHost(this),
                        DnsPolicyManager.ADB_GRANT_COMMAND
                    )
                )
                .setPositiveButton(R.string.hard_dns_set_now) { _, _ -> setup.startFilterDnsSetup() }
                .setNegativeButton(android.R.string.cancel, null)
                .show()
            refreshStatus()
            return
        }

        AlertDialog.Builder(this)
            .setTitle(R.string.hard_dns_confirm_title)
            .setMessage(getString(R.string.hard_dns_confirm_message, DnsPolicyManager.targetHost(this)))
            .setNegativeButton(android.R.string.cancel, null)
            .setPositiveButton(R.string.hard_dns_confirm_button) { _, _ ->
                HardDnsBlockManager.enable(this)
                refreshStatus()
                refreshPasswordAndDnsStatus()
                refreshHardDnsStatus()
                permanentBlocks.refresh()
                startBrowserCheck()
            }
            .show()
    }

    private fun startBrowserCheck() {
        if (BrowserDnsCheck.isRunning()) {
            Toast.makeText(this, R.string.hard_dns_check_running, Toast.LENGTH_SHORT).show()
            return
        }
        val count = BrowserDnsCheck.start(this, returnToApp = true)
        if (count == 0) {
            Toast.makeText(this, R.string.hard_dns_no_browsers, Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, getString(R.string.hard_dns_check_started, count), Toast.LENGTH_LONG).show()
        }
    }

    private fun refreshHardDnsStatus() {
        hardDnsSummaryText.text = getString(R.string.hard_dns_summary, DnsPolicyManager.targetHost(this))
        val enabled = HardDnsBlockManager.isEnabled(this)
        hardDnsBlockButton.text = getString(
            if (enabled) R.string.hard_dns_recheck_button else R.string.hard_dns_button
        )

        hardDnsStatusText.text = when {
            !enabled -> getString(R.string.hard_dns_status_off)
            !DnsPolicyManager.isFilterDnsSet(this) ->
                getString(R.string.hard_dns_status_on_filter_off, DnsPolicyManager.targetHost(this))
            else -> getString(
                R.string.hard_dns_status_on,
                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                    .format(Date(HardDnsBlockManager.getEnabledAt(this)))
            )
        }

        hardDnsGrantText.visibility = View.VISIBLE
        hardDnsGrantText.text = if (DnsPolicyManager.canWriteSecureSettings(this)) {
            getString(R.string.hard_dns_grant_active)
        } else {
            getString(R.string.hard_dns_grant_hint, DnsPolicyManager.ADB_GRANT_COMMAND)
        }

        if (!enabled) {
            hardDnsBrowsersText.visibility = View.GONE
            return
        }
        val lines = HardDnsBlockManager.getInstalledBrowserResults(this).map { (pkg, result) ->
            val name = HardDnsBlockManager.appLabel(this, pkg)
            getString(
                when (result) {
                    HardDnsBlockManager.BrowserResult.PASSED -> R.string.hard_dns_browser_passed
                    HardDnsBlockManager.BrowserResult.BYPASSING -> R.string.hard_dns_browser_bypassing
                    HardDnsBlockManager.BrowserResult.UNVERIFIED -> R.string.hard_dns_browser_unverified
                    null -> R.string.hard_dns_browser_unchecked
                },
                name
            )
        }
        hardDnsBrowsersText.visibility = View.VISIBLE
        hardDnsBrowsersText.text = (listOf(getString(R.string.hard_dns_browsers_header)) + lines)
            .joinToString("\n")
    }

    private fun showBrowserCheckSummaryDialog() {
        val results = HardDnsBlockManager.getInstalledBrowserResults(this)
        fun namesWith(result: HardDnsBlockManager.BrowserResult) = results
            .filter { it.second == result }
            .joinToString(", ") { HardDnsBlockManager.appLabel(this, it.first) }

        val bypassing = namesWith(HardDnsBlockManager.BrowserResult.BYPASSING)
        val unverified = namesWith(HardDnsBlockManager.BrowserResult.UNVERIFIED)
        val anyPassed = results.any { it.second == HardDnsBlockManager.BrowserResult.PASSED }
        var message = when {
            bypassing.isNotEmpty() -> getString(R.string.hard_dns_check_done_bypassing, bypassing)
            anyPassed -> getString(R.string.hard_dns_check_done_ok)
            else -> ""
        }
        if (unverified.isNotEmpty()) {
            message += getString(R.string.hard_dns_check_done_unverified, unverified)
        }
        message = message.trim()

        AlertDialog.Builder(this)
            .setTitle(R.string.hard_dns_check_done_title)
            .setMessage(message)
            .setPositiveButton(android.R.string.ok, null)
            .show()
    }

    private fun addBlockedApp() {
        val name = blockedAppNameInput.text.toString()
        if (BlockedAppsManager.addName(this, name)) {
            blockedAppNameInput.text.clear()
            refreshBlockedAppsList()
            Toast.makeText(this, getString(R.string.blocked_app_added, name.trim()), Toast.LENGTH_SHORT).show()
        } else if (name.trim().isNotEmpty()) {
            Toast.makeText(this, getString(R.string.blocked_app_duplicate, name.trim()), Toast.LENGTH_SHORT).show()
        }
    }

    private fun removeBlockedApp(name: String) {
        val doRemove = {
            BlockedAppsManager.removeName(this, name)
            refreshBlockedAppsList()
        }

        if (PasswordManager.isPasswordSet(this)) {
            PasswordDialog.showVerify(this, getString(R.string.enter_password_title), onSuccess = doRemove)
        } else {
            doRemove()
        }
    }

    private fun refreshBlockedAppsList() {
        val names = BlockedAppsManager.getBlockedNames(this)
        blockedAppsEmptyText.visibility = if (names.isEmpty()) View.VISIBLE else View.GONE
        blockedAppsListContainer.removeAllViews()

        for (name in names) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (8 * resources.displayMetrics.density).toInt()
                }
            }

            val label = TextView(this).apply {
                text = name
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val removeButton = Button(this).apply {
                text = getString(R.string.remove_blocked_app)
                setOnClickListener { removeBlockedApp(name) }
            }

            row.addView(label)
            row.addView(removeButton)
            blockedAppsListContainer.addView(row)
        }
    }

    private fun addBlockedSite() {
        val input = blockedSiteInput.text.toString()
        val normalized = BlockedSitesManager.normalizeInput(input)

        if (normalized == null) {
            if (input.trim().isNotEmpty()) {
                Toast.makeText(this, R.string.blocked_site_invalid, Toast.LENGTH_SHORT).show()
            }
            return
        }

        if (BlockedSitesManager.addDomain(this, input)) {
            blockedSiteInput.text.clear()
            refreshBlockedSitesList()
            Toast.makeText(this, getString(R.string.blocked_site_added, normalized), Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, getString(R.string.blocked_site_duplicate, normalized), Toast.LENGTH_SHORT).show()
        }
    }

    private fun removeBlockedSite(domain: String) {
        val doRemove = {
            BlockedSitesManager.removeDomain(this, domain)
            refreshBlockedSitesList()
        }

        if (PasswordManager.isPasswordSet(this)) {
            PasswordDialog.showVerify(this, getString(R.string.enter_password_title), onSuccess = doRemove)
        } else {
            doRemove()
        }
    }

    private fun refreshBlockedSitesList() {
        val domains = BlockedSitesManager.getBlockedDomains(this)
        blockedSitesEmptyText.visibility = if (domains.isEmpty()) View.VISIBLE else View.GONE
        blockedSitesListContainer.removeAllViews()

        for (domain in domains) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (8 * resources.displayMetrics.density).toInt()
                }
            }

            val label = TextView(this).apply {
                text = domain
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val removeButton = Button(this).apply {
                text = getString(R.string.remove_blocked_app)
                setOnClickListener { removeBlockedSite(domain) }
            }

            row.addView(label)
            row.addView(removeButton)
            blockedSitesListContainer.addView(row)
        }
    }

    private fun addBlockedKeyword() {
        val input = blockedKeywordInput.text.toString()
        val normalized = BlockedKeywordsManager.normalizeInput(input)

        if (normalized == null) {
            if (input.trim().isNotEmpty()) {
                Toast.makeText(this, R.string.blocked_keyword_invalid, Toast.LENGTH_SHORT).show()
            }
            return
        }

        if (BlockedKeywordsManager.addKeyword(this, input)) {
            blockedKeywordInput.text.clear()
            refreshBlockedKeywordsList()
            Toast.makeText(this, getString(R.string.blocked_keyword_added, normalized), Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, getString(R.string.blocked_keyword_duplicate, normalized), Toast.LENGTH_SHORT).show()
        }
    }

    private fun removeBlockedKeyword(keyword: String) {
        val doRemove = {
            BlockedKeywordsManager.removeKeyword(this, keyword)
            refreshBlockedKeywordsList()
        }

        if (PasswordManager.isPasswordSet(this)) {
            PasswordDialog.showVerify(this, getString(R.string.enter_password_title), onSuccess = doRemove)
        } else {
            doRemove()
        }
    }

    private fun refreshBlockedKeywordsList() {
        val keywords = BlockedKeywordsManager.getBlockedKeywords(this)
        blockedKeywordsEmptyText.visibility = if (keywords.isEmpty()) View.VISIBLE else View.GONE
        blockedKeywordsListContainer.removeAllViews()

        for (keyword in keywords) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (8 * resources.displayMetrics.density).toInt()
                }
            }

            val label = TextView(this).apply {
                text = keyword
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val removeButton = Button(this).apply {
                text = getString(R.string.remove_blocked_app)
                setOnClickListener { removeBlockedKeyword(keyword) }
            }

            row.addView(label)
            row.addView(removeButton)
            blockedKeywordsListContainer.addView(row)
        }
    }

    private fun addLockedAlbum() {
        val input = lockedAlbumNameInput.text.toString()
        val name = AlbumLockManager.normalizeInput(input) ?: return

        if (AlbumLockManager.isLocked(this, name)) {
            Toast.makeText(this, getString(R.string.album_lock_duplicate, name), Toast.LENGTH_SHORT).show()
            return
        }

        PasswordDialog.showSetAlbumPassword(this, name) {
            lockedAlbumNameInput.text.clear()
            refreshLockedAlbumsList()
            Toast.makeText(this, getString(R.string.album_lock_added, name), Toast.LENGTH_SHORT).show()
        }
    }

    /** Changing or removing a lock needs that album's current password. */
    private fun changeLockedAlbumPassword(name: String) {
        PasswordDialog.showVerifyAlbum(this, name) {
            PasswordDialog.showSetAlbumPassword(this, name) {
                Toast.makeText(this, getString(R.string.album_lock_password_changed, name), Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun removeLockedAlbum(name: String) {
        PasswordDialog.showVerifyAlbum(this, name) {
            AlbumLockManager.removeAlbum(this, name)
            refreshLockedAlbumsList()
            Toast.makeText(this, getString(R.string.album_lock_removed, name), Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshLockedAlbumsList() {
        val albums = AlbumLockManager.getLockedAlbums(this)
        lockedAlbumsEmptyText.visibility = if (albums.isEmpty()) View.VISIBLE else View.GONE
        lockedAlbumsListContainer.removeAllViews()

        for (album in albums) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (8 * resources.displayMetrics.density).toInt()
                }
            }

            val label = TextView(this).apply {
                text = album
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val changeButton = Button(this).apply {
                text = getString(R.string.album_lock_change_password)
                setOnClickListener { changeLockedAlbumPassword(album) }
            }

            val removeButton = Button(this).apply {
                text = getString(R.string.remove_blocked_app)
                setOnClickListener { removeLockedAlbum(album) }
            }

            row.addView(label)
            row.addView(changeButton)
            row.addView(removeButton)
            lockedAlbumsListContainer.addView(row)
        }
    }

    private fun refreshAppTimersStatus() {
        val count = AppTimersManager.getTimedPackages(this).size
        appTimersStatusText.text = if (count == 0) {
            getString(R.string.app_timers_status_none)
        } else {
            getString(R.string.app_timers_status_count, count)
        }
    }

    private fun refreshStatus() {
        val isSet = DnsPolicyManager.isFilterDnsSet(this)
        dnsStatusDot.setBackgroundResource(
            if (isSet) R.drawable.dns_indicator_dot_active
            else R.drawable.dns_indicator_dot_inactive
        )
        dnsResultText.text = DnsPolicyManager.formatDnsStatus(this)

        val serviceEnabled = AccessibilityHelper.isServiceEnabled(this)
        accessibilityStatusText.text = if (serviceEnabled) {
            getString(R.string.accessibility_status_enabled)
        } else {
            getString(R.string.accessibility_status_disabled)
        }

        val batteryExempt = BatteryOptimizationHelper.isIgnoringOptimizations(this)
        batteryStatusText.text = if (batteryExempt) {
            getString(R.string.battery_status_enabled)
        } else {
            getString(R.string.battery_status_disabled)
        }
    }

}
