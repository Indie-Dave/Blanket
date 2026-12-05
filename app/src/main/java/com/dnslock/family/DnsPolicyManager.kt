package com.dnslock.family

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Inspection of the device's Private DNS setting via Settings.Global. Writing it
 * needs WRITE_SECURE_SETTINGS, which only adb can grant (see [ADB_GRANT_COMMAND]).
 */
object DnsPolicyManager {

    const val TARGET_HOST = "family.cloudflare-dns.com"
    const val ADB_GRANT_COMMAND =
        "adb shell pm grant com.dnslock.family android.permission.WRITE_SECURE_SETTINGS"

    private const val KEY_PRIVATE_DNS_MODE = "private_dns_mode"
    private const val KEY_PRIVATE_DNS_SPECIFIER = "private_dns_specifier"
    private const val MODE_OFF = "off"
    private const val MODE_OPPORTUNISTIC = "opportunistic"
    private const val MODE_PROVIDER_HOSTNAME = "hostname"

    val privateDnsModeUri get() = Settings.Global.getUriFor(KEY_PRIVATE_DNS_MODE)
    val privateDnsSpecifierUri get() = Settings.Global.getUriFor(KEY_PRIVATE_DNS_SPECIFIER)

    fun canWriteSecureSettings(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED

    /**
     * Sets Private DNS to [TARGET_HOST] in strict (hostname) mode when the adb grant
     * is present. Returns whether the filter DNS is active afterwards.
     */
    fun setFamilyDns(context: Context): Boolean {
        if (isFamilyDnsSet(context)) return true
        if (!canWriteSecureSettings(context)) return false
        return try {
            val resolver = context.contentResolver
            // Host first, so strict mode never briefly points at an old hostname.
            Settings.Global.putString(resolver, KEY_PRIVATE_DNS_SPECIFIER, TARGET_HOST)
            Settings.Global.putString(resolver, KEY_PRIVATE_DNS_MODE, MODE_PROVIDER_HOSTNAME)
            isFamilyDnsSet(context)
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

    fun isFamilyDnsSet(context: Context): Boolean {
        if (getPrivateDnsMode(context) != MODE_PROVIDER_HOSTNAME) {
            return false
        }
        return getPrivateDnsHost(context) == TARGET_HOST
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
}
