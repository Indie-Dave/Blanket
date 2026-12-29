package com.dnslock.family

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.TextView
import kotlin.math.abs

/**
 * Banner that explains why Blanket just closed or blocked something. It goes away
 * by itself after a few seconds, on tap, or when swiped left, right or up.
 */
object ProtectionInfoPopup {

    private val handler = Handler(Looper.getMainLooper())
    private var overlayView: View? = null
    private var windowManager: WindowManager? = null
    private var dismissRunnable: Runnable? = null
    private var currentAlertKey: String? = null
    private var mutedAlertKey: String? = null
    private var mutedUntil = 0L

    fun showBlockedApp(context: Context, appName: String, blockedKeyword: String) {
        show(
            context = context,
            title = context.getString(R.string.app_closed_title),
            message = context.getString(R.string.app_closed_blocked_reason, appName, blockedKeyword)
        )
    }

    fun showPermanentlyBlockedApp(context: Context, appName: String) {
        show(
            context = context,
            title = context.getString(R.string.app_closed_title),
            message = context.getString(R.string.app_closed_permanent_reason, appName)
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

    /** Takes the banner down right away (e.g. when the screen turns off). */
    fun hide() {
        handler.post { overlayView?.let { dismiss(it, ALERT_REPEAT_MS) } }
    }

    private fun show(context: Context, title: String, message: String) {
        handler.post {
            val alertKey = "$title|$message"
            // Same banner still up: leave it alone so its timeout keeps running.
            if (overlayView != null && alertKey == currentAlertKey) return@post
            if (alertKey == mutedAlertKey && SystemClock.elapsedRealtime() < mutedUntil) return@post

            removeOverlay()

            val view = LayoutInflater.from(context).inflate(R.layout.protection_alert_overlay, null)
            view.findViewById<TextView>(R.id.alertTitle).text = title
            view.findViewById<TextView>(R.id.alertMessage).text = message
            view.setOnClickListener { dismiss(view, USER_DISMISS_MUTE_MS) }
            attachSwipeToDismiss(view)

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

            try {
                wm.addView(view, params)
            } catch (_: WindowManager.BadTokenException) {
                return@post
            } catch (_: IllegalStateException) {
                return@post
            }
            overlayView = view
            windowManager = wm
            currentAlertKey = alertKey
            scheduleTimeout(view)
        }
    }

    /** Swipe left, right or up to throw the banner away; a tap goes to the click listener. */
    @SuppressLint("ClickableViewAccessibility") // Taps still go through performClick().
    private fun attachSwipeToDismiss(view: View) {
        val config = ViewConfiguration.get(view.context)
        val touchSlop = config.scaledTouchSlop
        val minFling = config.scaledMinimumFlingVelocity * 4
        var downX = 0f
        var downY = 0f
        var dragging = false
        var horizontal = false
        var tracker: VelocityTracker? = null

        // The view moves under the finger, so track in screen coordinates.
        fun track(event: MotionEvent) {
            val copy = MotionEvent.obtain(event)
            copy.setLocation(event.rawX, event.rawY)
            tracker?.addMovement(copy)
            copy.recycle()
        }

        fun follow(v: View, event: MotionEvent) {
            val dx = event.rawX - downX
            val dy = event.rawY - downY
            if (!dragging && (abs(dx) > touchSlop || abs(dy) > touchSlop)) {
                dragging = true
                horizontal = abs(dx) >= abs(dy)
            }
            if (dragging) {
                if (horizontal) {
                    v.translationX = dx
                    v.alpha = 1f - (abs(dx) / v.width.coerceAtLeast(1)).coerceIn(0f, 0.8f)
                } else {
                    v.translationY = dy.coerceAtMost(0f)
                }
            }
        }

        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    cancelTimeout()
                    v.animate().cancel()
                    downX = event.rawX
                    downY = event.rawY
                    dragging = false
                    tracker?.recycle()
                    tracker = VelocityTracker.obtain()
                    track(event)
                }

                MotionEvent.ACTION_MOVE -> {
                    track(event)
                    follow(v, event)
                }

                MotionEvent.ACTION_UP -> {
                    track(event)
                    // On a busy phone the last moves can be missing, so count the release point too.
                    follow(v, event)
                    tracker?.computeCurrentVelocity(1_000)
                    val velocity = tracker?.let { if (horizontal) it.xVelocity else it.yVelocity } ?: 0f
                    tracker?.recycle()
                    tracker = null

                    val offset = if (horizontal) v.translationX else v.translationY
                    val size = (if (horizontal) v.width else v.height).coerceAtLeast(1)
                    when {
                        !dragging -> v.performClick()
                        shouldDismissSwipe(offset, size, velocity, minFling) -> {
                            val target = if (offset < 0f) -size.toFloat() else size.toFloat()
                            val exit = v.animate().alpha(0f).setDuration(SWIPE_OUT_MS)
                            if (horizontal) exit.translationX(target) else exit.translationY(target)
                            exit.withEndAction { dismiss(v, USER_DISMISS_MUTE_MS) }
                        }
                        else -> settleBack(v)
                    }
                }

                MotionEvent.ACTION_CANCEL -> {
                    tracker?.recycle()
                    tracker = null
                    settleBack(v)
                }
            }
            true
        }
    }

    private fun settleBack(view: View) {
        view.animate().translationX(0f).translationY(0f).alpha(1f).setDuration(SWIPE_OUT_MS)
        scheduleTimeout(view)
    }

    private fun scheduleTimeout(view: View) {
        cancelTimeout()
        val runnable = Runnable { dismiss(view, ALERT_REPEAT_MS) }
        dismissRunnable = runnable
        handler.postDelayed(runnable, ALERT_TIMEOUT_MS)
    }

    private fun cancelTimeout() {
        dismissRunnable?.let(handler::removeCallbacks)
        dismissRunnable = null
    }

    /** Removes [view] if it is still the current banner and mutes the same alert for [muteMs]. */
    private fun dismiss(view: View, muteMs: Long) {
        if (view !== overlayView) return
        mutedAlertKey = currentAlertKey
        mutedUntil = SystemClock.elapsedRealtime() + muteMs
        removeOverlay()
    }

    private fun removeOverlay() {
        cancelTimeout()
        currentAlertKey = null
        val view = overlayView ?: return
        try {
            windowManager?.removeViewImmediate(view)
        } catch (_: IllegalArgumentException) {
        }
        overlayView = null
        windowManager = null
    }

    private const val ALERT_TIMEOUT_MS = 6_000L

    /** The same alert stays quiet this long after it timed out / after the user dismissed it. */
    private const val ALERT_REPEAT_MS = 2_000L
    private const val USER_DISMISS_MUTE_MS = 8_000L
    private const val SWIPE_OUT_MS = 150L
}

private const val SWIPE_DISMISS_FRACTION = 0.3f

/** Far enough, or a quick flick in the direction the banner was dragged. */
internal fun shouldDismissSwipe(offset: Float, size: Int, velocity: Float, minFling: Int): Boolean {
    if (offset == 0f) return false
    if (abs(offset) > size * SWIPE_DISMISS_FRACTION) return true
    return abs(velocity) > minFling && (velocity < 0f) == (offset < 0f)
}
