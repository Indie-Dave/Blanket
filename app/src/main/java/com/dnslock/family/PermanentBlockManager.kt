package com.dnslock.family

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.telecom.TelecomManager

/**
 * Apps and websites on the "Permanent" tab. They are blocked like the other block
 * lists, but while the hard DNS block is active nothing can be taken off again,
 * not even with the password.
 *
 * Because a wrong entry can't be undone then, apps are stored as exact package
 * names (picked from the installed apps) and websites need a full domain. Loose
 * matches such as "com" would otherwise lock the whole phone for good.
 */
object PermanentBlockManager {

    private const val PREFS_NAME = "permanent_blocks"
    private const val KEY_APPS = "apps"
    private const val KEY_SITES = "sites"

    /** While true, entries can only be added. */
    fun isLocked(context: Context): Boolean = HardDnsBlockManager.isEnabled(context)

    fun getApps(context: Context): Set<String> = read(context, KEY_APPS)

    fun getSites(context: Context): Set<String> = read(context, KEY_SITES)

    fun isAppBlocked(context: Context, packageName: String): Boolean =
        packageName in getApps(context)

    fun addApp(context: Context, packageName: String): Boolean {
        if (!canBlockApp(context, packageName)) return false
        return add(context, KEY_APPS, packageName)
    }

    /** @param domain a value returned by [normalizeSite]. */
    fun addSite(context: Context, domain: String): Boolean = add(context, KEY_SITES, domain)

    /** @return false if the hard lock is active and the app has to stay. */
    fun removeApp(context: Context, packageName: String): Boolean =
        remove(context, KEY_APPS, packageName)

    /** @return false if the hard lock is active and the website has to stay. */
    fun removeSite(context: Context, domain: String): Boolean =
        remove(context, KEY_SITES, domain)

    /** Blanket itself, the home screen and the phone app must stay usable. */
    fun canBlockApp(context: Context, packageName: String): Boolean {
        if (packageName == context.packageName) return false
        val dialer = context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage
        if (packageName == dialer) return false
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        @Suppress("DEPRECATION")
        val homePackage = context.packageManager
            .resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
        return packageName != homePackage
    }

    /**
     * Full domain for [input], or null if it isn't one. Google is refused because
     * blocked pages are redirected there, so blocking it would have no effect.
     */
    fun normalizeSite(input: String): String? {
        val domain = BlockedSitesManager.normalizeInput(input) ?: return null
        if (!DOMAIN.matches(domain)) return null
        return domain.takeUnless(BlockedSitesManager::isSafeRedirectHost)
    }

    private val DOMAIN = Regex("""([\p{L}\p{N}]([\p{L}\p{N}-]*[\p{L}\p{N}])?\.)+[\p{L}\p{N}-]{2,}""")

    private fun add(context: Context, key: String, value: String): Boolean {
        val values = read(context, key)
        if (value in values) return false
        prefs(context).edit().putStringSet(key, values + value).apply()
        return true
    }

    private fun remove(context: Context, key: String, value: String): Boolean {
        if (isLocked(context)) return false
        prefs(context).edit().putStringSet(key, read(context, key) - value).apply()
        return true
    }

    private fun read(context: Context, key: String): Set<String> =
        prefs(context).getStringSet(key, emptySet()).orEmpty().toSet()

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
