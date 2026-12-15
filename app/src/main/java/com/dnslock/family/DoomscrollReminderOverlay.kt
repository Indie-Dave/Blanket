package com.dnslock.family

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.TextView

/**
 * Full-screen "stop doomscrolling" card over Instagram / YouTube. It blocks
 * touches to the app below until the user picks "Close app" or waits out the
 * lock on "Keep scrolling".
 */
object DoomscrollReminderOverlay {

    private val handler = Handler(Looper.getMainLooper())
    private var overlayView: View? = null
    private var windowManager: WindowManager? = null
    private var countdownRunnable: Runnable? = null

    fun isShowing(): Boolean = overlayView != null

    /**
     * @param context the accessibility service (its token is needed for
     *   TYPE_ACCESSIBILITY_OVERLAY).
     */
    fun show(
        context: Context,
        appName: String,
        minutes: Int,
        reminderNumber: Int,
        continueLockSeconds: Int,
        onClose: () -> Unit,
        onContinue: () -> Unit
    ) {
        handler.post {
            removeOverlay()

            val view = LayoutInflater.from(context).inflate(R.layout.doomscroll_reminder_overlay, null)
            val title = view.findViewById<TextView>(R.id.doomscrollTitle)
            val message = view.findViewById<TextView>(R.id.doomscrollMessage)
            val stats = view.findViewById<TextView>(R.id.doomscrollStats)
            val closeButton = view.findViewById<Button>(R.id.doomscrollCloseButton)
            val continueButton = view.findViewById<Button>(R.id.doomscrollContinueButton)

            val messages = context.resources.getStringArray(R.array.doomscroll_reminder_messages)
            title.text = context.resources.getQuantityString(
                R.plurals.doomscroll_reminder_title, minutes, appName, minutes
            )
            message.text = messages[(reminderNumber - 1).mod(messages.size)]
            stats.text = context.getString(R.string.doomscroll_reminder_count, reminderNumber)
            closeButton.text = context.getString(R.string.doomscroll_close_app, appName)

            closeButton.setOnClickListener {
                removeOverlay()
                onClose()
            }
            continueButton.setOnClickListener {
                if (!continueButton.isEnabled) return@setOnClickListener
                removeOverlay()
                onContinue()
            }

            val unlockAt = System.currentTimeMillis() + continueLockSeconds * 1_000L
            val tick = object : Runnable {
                override fun run() {
                    val left = ((unlockAt - System.currentTimeMillis() + 999L) / 1_000L).toInt()
                    if (left > 0) {
                        continueButton.isEnabled = false
                        continueButton.text = context.getString(R.string.doomscroll_keep_scrolling_wait, left)
                        handler.postDelayed(this, 250L)
                    } else {
                        continueButton.isEnabled = true
                        continueButton.text = context.getString(R.string.doomscroll_keep_scrolling)
                    }
                }
            }
            countdownRunnable = tick
            tick.run()

            val wm = context.getSystemService(WindowManager::class.java)
            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )
            try {
                wm.addView(view, params)
            } catch (_: WindowManager.BadTokenException) {
                countdownRunnable?.let(handler::removeCallbacks)
                countdownRunnable = null
                return@post
            } catch (_: IllegalStateException) {
                countdownRunnable?.let(handler::removeCallbacks)
                countdownRunnable = null
                return@post
            }
            overlayView = view
            windowManager = wm
        }
    }

    fun hide() {
        handler.post { removeOverlay() }
    }

    private fun removeOverlay() {
        countdownRunnable?.let(handler::removeCallbacks)
        countdownRunnable = null
        val view = overlayView ?: return
        try {
            windowManager?.removeView(view)
        } catch (_: IllegalArgumentException) {
        }
        overlayView = null
        windowManager = null
    }
}
