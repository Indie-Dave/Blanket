package com.dnslock.family

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.annotation.StringRes

/**
 * Inspection of the device's Private DNS setting via Settings.Global, and the
 * choice of which adult-content filter it should point at. Writing it directly
 * needs WRITE_SECURE_SETTINGS, which only adb can grant (see [ADB_GRANT_COMMAND]);
 * without it [DnsAutoSetup] fills in the system Private DNS screen instead.
 */
object DnsPolicyManager {

    enum class FilterProvider(val host: String, @StringRes val labelRes: Int) {
        CLEANBROWSING_ADULT("adult-filter.dns.cleanbrowsing.org", R.string.filter_provider_cleanbrowsing),
        CLOUDFLARE_FAMILY("family.cloudflare-dns.com", R.string.filter_provider_cloudflare);

        /** The browser check page can only confirm Cloudflare's resolver directly. */
        val isCloudflare: Boolean get() = this == CLOUDFLARE_FAMILY
    }

    val DEFAULT_PROVIDER = FilterProvider.CLEANBROWSING_ADULT

    const val ADB_GRANT_COMMAND =
        "adb shell pm grant com.dnslock.family android.permission.WRITE_SECURE_SETTINGS"

    private const val PREFS_NAME = "dns_filter"
    private const val KEY_PROVIDER = "provider"

    private const val KEY_PRIVATE_DNS_MODE = "private_dns_mode"
    private const val KEY_PRIVATE_DNS_SPECIFIER = "private_dns_specifier"
    private const val MODE_OFF = "off"
    private const val MODE_OPPORTUNISTIC = "opportunistic"
    private const val MODE_PROVIDER_HOSTNAME = "hostname"

    val privateDnsModeUri get() = Settings.Global.getUriFor(KEY_PRIVATE_DNS_MODE)
    val privateDnsSpecifierUri get() = Settings.Global.getUriFor(KEY_PRIVATE_DNS_SPECIFIER)

    /**
     * The filter Private DNS should use. Fresh installs get the CleanBrowsing adult
     * filter; installs that already hard-locked Cloudflare's family filter before
     * the choice existed keep it, so a permanent lock never switches by itself.
     */
    fun getProvider(context: Context): FilterProvider {
        val prefs = prefs(context)
        val stored = prefs.getString(KEY_PROVIDER, null)
        FilterProvider.values().firstOrNull { it.name == stored }?.let { return it }

        val initial = if (HardDnsBlockManager.isEnabled(context)) {
            FilterProvider.CLOUDFLARE_FAMILY
        } else {
            DEFAULT_PROVIDER
        }
        prefs.edit().putString(KEY_PROVIDER, initial.name).apply()
        return initial
    }

    fun setProvider(context: Context, provider: FilterProvider) {
        prefs(context).edit().putString(KEY_PROVIDER, provider.name).commit()
    }

    fun targetHost(context: Context): String = getProvider(context).host

    fun providerLabel(context: Context, provider: FilterProvider = getProvider(context)): String =
        context.getString(provider.labelRes)

    fun canWriteSecureSettings(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Sets Private DNS to the chosen filter in strict (hostname) mode when the adb
     * grant is present. Returns whether the filter DNS is active afterwards.
     */
    fun setFilterDns(context: Context): Boolean {
        if (isFilterDnsSet(context)) return true
        if (!canWriteSecureSettings(context)) return false
        return try {
            val resolver = context.contentResolver
            // Host first, so strict mode never briefly points at an old hostname.
            Settings.Global.putString(resolver, KEY_PRIVATE_DNS_SPECIFIER, targetHost(context))
            Settings.Global.putString(resolver, KEY_PRIVATE_DNS_MODE, MODE_PROVIDER_HOSTNAME)
            isFilterDnsSet(context)
        } catch (_: SecurityException) {
            false
        }
    }

    fun getPrivateDnsMode(context: Context): String =
        Settings.Global.getString(context.contentResolver, KEY_PRIVATE_DNS_MODE)
            ?: MODE_OFF

    fun getPrivateDnsHost(context: Context): String? {
        if (getPrivateDnsMode(context) != MODE_PROVIDER_HOSTNAME) {
            return null
        }
        return Settings.Global.getString(context.contentResolver, KEY_PRIVATE_DNS_SPECIFIER)
            ?.trim()?.lowercase()?.removeSuffix(".")
    }

    /** Whether Private DNS points at the chosen filter in strict mode. */
    fun isFilterDnsSet(context: Context): Boolean {
        if (getPrivateDnsMode(context) != MODE_PROVIDER_HOSTNAME) {
            return false
        }
        return getPrivateDnsHost(context) == targetHost(context)
    }

    /** Whether Private DNS points at any of the known filters (not only the chosen one). */
    fun isAnyFilterDnsSet(context: Context): Boolean {
        val host = getPrivateDnsHost(context) ?: return false
        return FilterProvider.values().any { it.host == host }
    }

    fun formatDnsStatus(context: Context): String {
        return when (val mode = getPrivateDnsMode(context)) {
            MODE_OFF -> context.getString(R.string.dns_status_off)
            MODE_OPPORTUNISTIC -> context.getString(R.string.dns_status_automatic)
            MODE_PROVIDER_HOSTNAME -> {
                val host = getPrivateDnsHost(context)
                    ?: context.getString(R.string.dns_status_unknown_host)
                context.getString(R.string.dns_status_host, host)
            }
            else -> context.getString(R.string.dns_status_mode, mode)
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
