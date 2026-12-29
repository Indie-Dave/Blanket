package com.dnslock.family

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/**
 * Permanent "hard block" of the adult-content filter DNS.
 *
 * Once enabled it cannot be turned off from the app, not even with the password:
 * - system Private DNS is forced to the chosen filter ([DnsPolicyManager.targetHost]) (rewritten on
 *   every change when the adb WRITE_SECURE_SETTINGS grant is present),
 * - DNS and browser Secure DNS settings screens stay blocked with no unlock window,
 * - Blanket's accessibility service can no longer be switched off with the password,
 * - every browser is checked (see [BrowserDnsCheck]); browsers that resolve through
 *   their own DNS instead of the filter are closed whenever they are opened,
 * - apps and websites on the permanent list ([PermanentBlockManager]) can't be removed.
 */
object HardDnsBlockManager {

    enum class BrowserResult { PASSED, BYPASSING, UNVERIFIED }

    private const val PREFS_NAME = "hard_dns_block"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_ENABLED_AT = "enabled_at"
    private const val KEY_RESULT_PREFIX = "browser_result:"

    fun isEnabled(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ENABLED, false)

    fun getEnabledAt(context: Context): Long =
        prefs(context).getLong(KEY_ENABLED_AT, 0L)

    /** One-way: there is deliberately no disable(). */
    fun enable(context: Context) {
        if (isEnabled(context)) return
        prefs(context).edit()
            .putBoolean(KEY_ENABLED, true)
            .putLong(KEY_ENABLED_AT, System.currentTimeMillis())
            .commit()
        PasswordManager.lockDns(context)
        PasswordManager.lockAccessibility(context)
    }

    fun getBrowserResult(context: Context, packageName: String): BrowserResult? {
        val raw = prefs(context).getString(KEY_RESULT_PREFIX + packageName, null) ?: return null
        return BrowserResult.values().firstOrNull { it.name == raw }
    }

    fun setBrowserResult(context: Context, packageName: String, result: BrowserResult) {
        prefs(context).edit()
            .putString(KEY_RESULT_PREFIX + packageName, result.name)
            .apply()
    }

    /** Results for browsers that are still installed, sorted by app name. */
    fun getInstalledBrowserResults(context: Context): List<Pair<String, BrowserResult?>> =
        installedBrowsers(context).map { it to getBrowserResult(context, it) }

    /**
     * Browsers that are actually installed and can open a web link (BrowserApps
     * also lists well-known packages that may not be installed).
     */
    fun installedBrowsers(context: Context): List<String> {
        val pm = context.packageManager
        return BrowserApps.getPackages(context)
            .filter { pkg -> canOpenCheckPage(pm, pkg) }
            .sortedBy { appLabel(context, it).lowercase() }
    }

    fun appLabel(context: Context, packageName: String): String =
        BlockedAppsManager.getAppDisplayName(context, packageName)

    private fun canOpenCheckPage(pm: PackageManager, packageName: String): Boolean {
        if (pm.getLaunchIntentForPackage(packageName) == null) return false
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(BrowserDnsCheck.CHECK_URL))
            .setPackage(packageName)
        return try {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0).isNotEmpty()
        } catch (_: Exception) {
            false
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
