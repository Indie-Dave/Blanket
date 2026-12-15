package com.dnslock.family

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Toast

/**
 * One-tap setup of the filter Private DNS.
 *
 * - With the adb WRITE_SECURE_SETTINGS grant the setting is written directly.
 * - Otherwise Blanket opens the system network settings and its accessibility
 *   service ([PrivateDnsAutomator]) walks to the Private DNS screen, picks
 *   "Private DNS provider hostname", types the filter host and taps Save.
 *
 * While a setup runs (and, after a failed run, for a short manual window) the DNS
 * screen lock stands aside, but only as long as the filter is NOT active: the
 * moment it is set the lock is back, so this can't be used to switch DNS off.
 */
object DnsAutoSetup {

    enum class StartResult { ALREADY_SET, SET_DIRECTLY, STARTED, NEEDS_ACCESSIBILITY }

    const val EXTRA_DNS_SETUP_DONE = "com.dnslock.family.DNS_SETUP_DONE"

    private const val TIMEOUT_MS = 45_000L
    private const val MANUAL_WINDOW_MS = 3 * 60 * 1000L

    @Volatile
    private var running = false

    @Volatile
    private var activeUntil = 0L

    @Volatile
    private var manualUntil = 0L

    /** Set by the accessibility service so it starts driving Settings right away. */
    @Volatile
    var onStarted: (() -> Unit)? = null

    fun isRunning(): Boolean = running

    fun hasTimedOut(): Boolean = running && System.currentTimeMillis() > activeUntil

    /** Whether the DNS screen lock should let the Private DNS screens through right now. */
    fun isGuardSuspended(context: Context): Boolean {
        val now = System.currentTimeMillis()
        val window = (running && now <= activeUntil) || now <= manualUntil
        return window && !DnsPolicyManager.isFilterDnsSet(context)
    }

    fun start(context: Context): StartResult {
        if (DnsPolicyManager.isFilterDnsSet(context)) return StartResult.ALREADY_SET
        if (DnsPolicyManager.setFilterDns(context)) return StartResult.SET_DIRECTLY
        if (!AccessibilityHelper.isServiceEnabled(context)) return StartResult.NEEDS_ACCESSIBILITY

        PrivateDnsAutomator.resetState()
        manualUntil = 0L
        activeUntil = System.currentTimeMillis() + TIMEOUT_MS
        running = true

        val flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        val opened = listOf(Settings.ACTION_WIRELESS_SETTINGS, Settings.ACTION_SETTINGS).any { action ->
            try {
                context.startActivity(Intent(action).addFlags(flags))
                true
            } catch (_: Exception) {
                false
            }
        }
        if (!opened) {
            running = false
            activeUntil = 0L
            return StartResult.NEEDS_ACCESSIBILITY
        }
        onStarted?.invoke()
        return StartResult.STARTED
    }

    internal fun finishSuccess(context: Context) {
        running = false
        activeUntil = 0L
        manualUntil = 0L
        Toast.makeText(
            context,
            context.getString(R.string.dns_setup_done, DnsPolicyManager.targetHost(context)),
            Toast.LENGTH_LONG
        ).show()
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            )
            putExtra(EXTRA_DNS_SETUP_DONE, true)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    /** Automation didn't get there: hand over to the user with the host on the clipboard. */
    internal fun finishFailed(context: Context) {
        running = false
        activeUntil = 0L
        manualUntil = System.currentTimeMillis() + MANUAL_WINDOW_MS
        copyHostToClipboard(context)
        Toast.makeText(
            context,
            context.getString(R.string.dns_setup_manual_fallback, DnsPolicyManager.targetHost(context)),
            Toast.LENGTH_LONG
        ).show()
    }

    /** The user left Settings mid-way: stop quietly. */
    internal fun cancel() {
        running = false
        activeUntil = 0L
    }

    fun copyHostToClipboard(context: Context) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
        val host = DnsPolicyManager.targetHost(context)
        clipboard.setPrimaryClip(ClipData.newPlainText(host, host))
    }
}

/**
 * Drives the system Settings UI to the Private DNS dialog and fills it in. Works on
 * AOSP / Pixel (Network & internet → Private DNS) and Samsung One UI (Connections →
 * More connection settings → Private DNS), in English and German.
 */
class PrivateDnsAutomator(
    private val service: AccessibilityService,
    private val settingsPackages: Set<String>
) {

    companion object {
        private const val ACTION_GAP_MS = 450L
        private const val LEFT_SETTINGS_GRACE_MS = 3_000L
        private const val MAX_ENTRY_CLICKS = 4
        private const val MAX_NAV_CLICKS = 1
        private const val MAX_SCROLLS = 6
        private const val MAX_SET_TEXT = 5
        private const val MAX_SAVE_CLICKS = 4
        private const val MAX_TREE_DEPTH = 30
        /** Ticks with nothing to do before giving up (screens can be slow to appear). */
        private const val MAX_IDLE_TICKS = 5

        private val privateDnsLabels = setOf(
            "private dns",
            "privates dns",
            "privater dns",
            "privater dnsserver"
        )

        /** Screens on the way to Private DNS, tried at most once each. */
        private val navigationLabels = listOf(
            "more connection settings",
            "additional connection settings",
            "weitere verbindungseinstellungen",
            "advanced",
            "erweitert",
            "network & internet",
            "netzwerk & internet",
            "network and internet",
            "connections",
            "verbindungen"
        )

        private val saveLabels = setOf("save", "speichern", "ok", "done", "fertig")

        private val toolbarViewIdSuffixes = listOf(
            "action_bar_title",
            "toolbar_title",
            "collapse_title",
            "title_bar",
            "alertTitle"
        )

        // Shared between service instances so a restart mid-run doesn't loop.
        private var lastActionAt = 0L
        private var settingsSeen = false
        private var leftSettingsAt = 0L
        private var scrolls = 0
        private var setTextCount = 0
        private var saveClicks = 0
        private var lastRadioClickAt = 0L
        private var idleTicks = 0
        private val clickCounts = mutableMapOf<String, Int>()

        fun resetState() {
            lastActionAt = 0L
            settingsSeen = false
            leftSettingsAt = 0L
            scrolls = 0
            setTextCount = 0
            saveClicks = 0
            lastRadioClickAt = 0L
            idleTicks = 0
            clickCounts.clear()
        }
    }

    /** Runs one step. Returns whether the setup is still in progress. */
    fun tick(): Boolean {
        if (!DnsAutoSetup.isRunning()) return false

        if (DnsPolicyManager.isFilterDnsSet(service)) {
            DnsAutoSetup.finishSuccess(service)
            return false
        }
        if (DnsAutoSetup.hasTimedOut()) {
            DnsAutoSetup.finishFailed(service)
            return false
        }

        val now = System.currentTimeMillis()
        if (now - lastActionAt < ACTION_GAP_MS) return true

        val root = service.rootInActiveWindow ?: return true
        val nodes = mutableListOf<AccessibilityNodeInfo>()
        try {
            val pkg = root.packageName?.toString()
            if (pkg !in settingsPackages) {
                // Blanket itself is still in front until Settings opens.
                if (settingsSeen && pkg != service.packageName) {
                    if (leftSettingsAt == 0L) {
                        leftSettingsAt = now
                    } else if (now - leftSettingsAt > LEFT_SETTINGS_GRACE_MS) {
                        DnsAutoSetup.cancel()
                        return false
                    }
                }
                return true
            }
            settingsSeen = true
            leftSettingsAt = 0L

            collect(root, 0, nodes)
            if (step(nodes)) {
                lastActionAt = now
                idleTicks = 0
            } else if (++idleTicks >= MAX_IDLE_TICKS) {
                // Nothing left to try on this screen: let the user take over.
                DnsAutoSetup.finishFailed(service)
                return false
            }
            return true
        } finally {
            nodes.forEach { if (it != root) recycleQuietly(it) }
            recycleQuietly(root)
        }
    }

    /** Returns false when there is nothing more the automation can do here. */
    private fun step(nodes: List<AccessibilityNodeInfo>): Boolean {
        val host = DnsPolicyManager.targetHost(service)
        val editText = nodes.firstOrNull { isEditText(it) }
        val hostnameOption = nodes.firstOrNull { node ->
            !isEditText(node) && labelOf(node).contains("hostname")
        }

        // 1. The Private DNS dialog / screen itself.
        if (editText != null || hostnameOption != null) {
            return fillPrivateDnsDialog(nodes, editText, hostnameOption, host)
        }

        // 2. The "Private DNS" entry on the network settings screen.
        nodes.firstOrNull { labelOf(it) in privateDnsLabels && !isToolbarTitle(it) }?.let { entry ->
            if (clickOnce("private_dns", entry, MAX_ENTRY_CLICKS)) return true
        }

        // 3. Screens on the way there.
        for (label in navigationLabels) {
            val node = nodes.firstOrNull { labelOf(it) == label && !isToolbarTitle(it) } ?: continue
            if (clickOnce("nav:$label", node, MAX_NAV_CLICKS)) return true
        }

        // 4. The entry may be further down the list.
        if (scrolls < MAX_SCROLLS) {
            val scrollable = nodes.firstOrNull { it.isScrollable }
            if (scrollable != null &&
                scrollable.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
            ) {
                scrolls++
                return true
            }
        }
        return false
    }

    private fun fillPrivateDnsDialog(
        nodes: List<AccessibilityNodeInfo>,
        editText: AccessibilityNodeInfo?,
        hostnameOption: AccessibilityNodeInfo?,
        host: String
    ): Boolean {
        val now = System.currentTimeMillis()

        // Select "Private DNS provider hostname".
        if (hostnameOption != null) {
            val checked = isOptionChecked(hostnameOption)
            val needsSelect = checked == false ||
                (checked == null && (editText == null || !editText.isEnabled))
            if (needsSelect) {
                if (now - lastRadioClickAt < 1_200L) return true
                lastRadioClickAt = now
                click(hostnameOption)
                return true
            }
        }

        if (editText == null || !editText.isEnabled) return true // still appearing

        // Type the filter host.
        val current = editText.text?.toString()?.trim()?.lowercase().orEmpty()
        if (current != host) {
            if (setTextCount >= MAX_SET_TEXT) return false
            setTextCount++
            editText.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
            val args = Bundle().apply {
                putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, host)
            }
            editText.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
            return true
        }

        // Save.
        val save = nodes.firstOrNull { labelOf(it) in saveLabels && !isEditText(it) } ?: return true
        if (saveClicks >= MAX_SAVE_CLICKS) return false
        saveClicks++
        click(save)
        return true
    }

    /** true / false when a radio or switch tells us, null when the UI doesn't say. */
    private fun isOptionChecked(option: AccessibilityNodeInfo): Boolean? {
        if (option.isCheckable) return option.isChecked
        val row = clickableAncestor(option) ?: return null
        return findCheckable(row, 0)?.isChecked
    }

    private fun findCheckable(node: AccessibilityNodeInfo, depth: Int): AccessibilityNodeInfo? {
        if (depth > 4) return null
        if (node.isCheckable) return node
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            findCheckable(child, depth + 1)?.let { return it }
        }
        return null
    }

    private fun clickOnce(key: String, node: AccessibilityNodeInfo, max: Int): Boolean {
        val count = clickCounts.getOrDefault(key, 0)
        if (count >= max) return false
        if (!click(node)) return false
        clickCounts[key] = count + 1
        return true
    }

    private fun click(node: AccessibilityNodeInfo): Boolean {
        val target = if (node.isClickable) node else clickableAncestor(node) ?: return false
        return target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun clickableAncestor(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var current: AccessibilityNodeInfo? = node.parent
        var depth = 0
        while (current != null && depth < 5) {
            if (current.isClickable) return current
            current = current.parent
            depth++
        }
        return null
    }

    private fun isEditText(node: AccessibilityNodeInfo): Boolean =
        node.isEditable || node.className?.toString()?.endsWith("EditText") == true

    private fun isToolbarTitle(node: AccessibilityNodeInfo): Boolean {
        val viewId = node.viewIdResourceName.orEmpty()
        return toolbarViewIdSuffixes.any { viewId.endsWith(it) }
    }

    private fun labelOf(node: AccessibilityNodeInfo): String {
        val raw = node.text?.toString() ?: node.contentDescription?.toString() ?: return ""
        return raw.trim()
            .replace("-", "")
            .replace(Regex("\\s+"), " ")
            .lowercase()
    }

    private fun collect(node: AccessibilityNodeInfo, depth: Int, out: MutableList<AccessibilityNodeInfo>) {
        out.add(node)
        if (depth >= MAX_TREE_DEPTH) return
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            collect(child, depth + 1, out)
        }
    }

    @Suppress("DEPRECATION")
    private fun recycleQuietly(node: AccessibilityNodeInfo) {
        try {
            node.recycle()
        } catch (_: Exception) {
        }
    }
}
