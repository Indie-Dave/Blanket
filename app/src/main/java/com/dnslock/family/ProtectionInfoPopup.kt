package com.dnslock.family

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.TextView

object ProtectionInfoPopup {

    private val handler = Handler(Looper.getMainLooper())
    private var overlayView: View? = null
    private var windowManager: WindowManager? = null
    private var dismissRunnable: Runnable? = null
    private var lastAlertKey: String? = null
    private var lastAlertAt = 0L

    fun showBlockedApp(context: Context, appName: String, blockedKeyword: String) {
        show(
            context = context,
            title = context.getString(R.string.app_closed_title),
            message = context.getString(R.string.app_closed_blocked_reason, appName, blockedKeyword)
        )
    }

    fun showBlockedSite(context: Context, domain: String) {
        show(
            context = context,
            title = context.getString(R.string.site_blocked_title),
            message = context.getString(R.string.site_blocked_reason, domain)
        )
    }

    fun showBlockedKeyword(context: Context, keyword: String) {
        show(
            context = context,
            title = context.getString(R.string.keyword_blocked_title),
            message = context.getString(R.string.keyword_blocked_reason, keyword)
        )
    }

    fun showUninstallBlocked(context: Context) {
        show(
            context = context,
            title = context.getString(R.string.app_closed_title),
            message = context.getString(R.string.app_closed_uninstall_reason)
        )
    }

    fun showForceStopBlocked(context: Context) {
        show(
            context = context,
            title = context.getString(R.string.force_stop_blocked_title),
            message = context.getString(R.string.force_stop_blocked_reason)
        )
    }

    fun showAccessibilityDisableBlocked(context: Context) {
        show(
            context = context,
            title = context.getString(R.string.accessibility_blocked_title),
            message = context.getString(R.string.accessibility_blocked_reason)
        )
    }

    fun showBlockedDnsSettings(context: Context) {
        show(
            context = context,
            title = context.getString(R.string.dns_browser_blocked_title),
            message = context.getString(R.string.dns_browser_blocked_reason)
        )
    }

    fun showHardDnsFilterOff(context: Context) {
        show(
            context = context,
            title = context.getString(R.string.hard_dns_filter_off_title),
            message = context.getString(R.string.hard_dns_filter_off_reason, DnsPolicyManager.targetHost(context))
        )
    }

    fun showHardDnsBrowserBypassing(context: Context, browserName: String) {
        show(
            context = context,
            title = context.getString(R.string.hard_dns_browser_bypassing_title),
            message = context.getString(R.string.hard_dns_browser_bypassing_reason, browserName)
        )
    }

    fun showHardDnsCheckingBrowser(context: Context, browserName: String) {
        show(
            context = context,
            title = context.getString(R.string.hard_dns_checking_title),
            message = context.getString(R.string.hard_dns_checking_reason, browserName)
        )
    }

    fun showBlockedShortForm(context: Context, kind: ShortFormBlockManager.Kind) {
        val message = when (kind) {
            ShortFormBlockManager.Kind.YOUTUBE_SHORTS ->
                context.getString(R.string.youtube_shorts_blocked_reason)
            ShortFormBlockManager.Kind.INSTAGRAM_REELS ->
                context.getString(R.string.instagram_reels_blocked_reason)
        }
        show(
            context = context,
            title = context.getString(R.string.short_form_blocked_title),
            message = message
        )
    }

    fun showAppTimerExceeded(context: Context, appName: String) {
        show(
            context = context,
            title = context.getString(R.string.app_timer_closed_title),
            message = context.getString(R.string.app_timer_closed_reason, appName)
        )
    }

    fun showAppScheduleBlocked(context: Context, appName: String, windowLabel: String) {
        show(
            context = context,
            title = context.getString(R.string.app_timer_closed_schedule_title),
            message = context.getString(R.string.app_timer_closed_schedule_reason, appName, windowLabel)
        )
    }

    private fun show(context: Context, title: String, message: String) {
        val alertKey = "$title|$message"
        val now = System.currentTimeMillis()
        if (alertKey == lastAlertKey && now - lastAlertAt < ALERT_DEBOUNCE_MS) return

        handler.post {
            if (alertKey == lastAlertKey && System.currentTimeMillis() - lastAlertAt < ALERT_DEBOUNCE_MS) {
                return@post
            }
            lastAlertKey = alertKey
            lastAlertAt = System.currentTimeMillis()

            removeOverlay()

            val view = LayoutInflater.from(context).inflate(R.layout.protection_alert_overlay, null)
            view.findViewById<TextView>(R.id.alertTitle).text = title
            view.findViewById<TextView>(R.id.alertMessage).text = message
            view.setOnClickListener { removeOverlay() }

            val wm = context.getSystemService(WindowManager::class.java)
            val topInset = (56 * context.resources.displayMetrics.density).toInt()
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
                y = topInset
            }

            wm.addView(view, params)
            overlayView = view
            windowManager = wm

            dismissRunnable = Runnable { removeOverlay() }
            handler.postDelayed(dismissRunnable!!, ALERT_TIMEOUT_MS)
        }
    }

    private fun removeOverlay() {
        dismissRunnable?.let { handler.removeCallbacks(it) }
        dismissRunnable = null

        val view = overlayView ?: return
        try {
            windowManager?.removeView(view)
        } catch (_: IllegalArgumentException) {
        }
        overlayView = null
        windowManager = null
    }

    private const val ALERT_TIMEOUT_MS = 6_000L
    private const val ALERT_DEBOUNCE_MS = 4_000L
}
