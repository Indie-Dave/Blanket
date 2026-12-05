package com.dnslock.family

import android.content.Context
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView

/**
 * Full-screen, opaque password screen shown over a locked Gallery album.
 * Lives in an accessibility overlay so it sits above the Gallery (also inside
 * Secure Folder) and can take keyboard input.
 */
object AlbumLockOverlay {

    private val handler = Handler(Looper.getMainLooper())
    private var overlayView: View? = null
    private var windowManager: WindowManager? = null
    private var shownAlbum: String? = null
    private var lockoutTick: Runnable? = null

    val isShowing: Boolean get() = overlayView != null

    val currentAlbum: String? get() = shownAlbum

    /**
     * Covers the screen for [albumName]. [onUnlocked] runs after the right password,
     * [onCancel] when the user taps Cancel or presses Back.
     */
    fun show(
        context: Context,
        albumName: String,
        onUnlocked: () -> Unit,
        onCancel: () -> Unit
    ) {
        if (shownAlbum.equals(albumName, ignoreCase = true) && overlayView != null) return
        hide()

        val root = BackInterceptLayout(context) {
            hide()
            onCancel()
        }
        LayoutInflater.from(context).inflate(R.layout.album_lock_overlay, root, true)

        val message = root.findViewById<TextView>(R.id.albumLockMessage)
        val input = root.findViewById<EditText>(R.id.albumLockPasswordInput)
        val error = root.findViewById<TextView>(R.id.albumLockError)
        val unlockButton = root.findViewById<Button>(R.id.albumLockUnlockButton)
        val cancelButton = root.findViewById<Button>(R.id.albumLockCancelButton)

        message.text = context.getString(R.string.album_lock_overlay_message, albumName)

        val submit = {
            when (AlbumLockManager.tryUnlock(context, albumName, input.text.toString())) {
                AlbumLockManager.UnlockResult.UNLOCKED -> {
                    hide()
                    onUnlocked()
                }
                AlbumLockManager.UnlockResult.WRONG_PASSWORD -> {
                    input.text.clear()
                    error.text = context.getString(R.string.password_incorrect)
                    error.visibility = View.VISIBLE
                }
                AlbumLockManager.UnlockResult.LOCKED_OUT -> {
                    input.text.clear()
                    showLockout(context, albumName, input, unlockButton, error)
                }
            }
        }

        unlockButton.setOnClickListener { submit() }
        cancelButton.setOnClickListener {
            hide()
            onCancel()
        }
        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                submit()
                true
            } else {
                false
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Focusable (no FLAG_NOT_FOCUSABLE) so the password field gets the keyboard.
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_SECURE,
            PixelFormat.OPAQUE
        ).apply {
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        }

        val wm = context.getSystemService(WindowManager::class.java)
        try {
            wm.addView(root, params)
        } catch (_: Exception) {
            return
        }
        overlayView = root
        windowManager = wm
        shownAlbum = albumName

        if (AlbumLockManager.lockoutRemainingMs(albumName) > 0L) {
            showLockout(context, albumName, input, unlockButton, error)
        } else {
            focusInput(context, input)
        }
    }

    fun hide() {
        lockoutTick?.let { handler.removeCallbacks(it) }
        lockoutTick = null
        val view = overlayView ?: return
        try {
            windowManager?.removeView(view)
        } catch (_: IllegalArgumentException) {
        }
        overlayView = null
        windowManager = null
        shownAlbum = null
    }

    private fun focusInput(context: Context, input: EditText) {
        input.requestFocus()
        input.postDelayed({
            context.getSystemService(InputMethodManager::class.java)
                ?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }, 150L)
    }

    private fun showLockout(
        context: Context,
        albumName: String,
        input: EditText,
        unlockButton: Button,
        error: TextView
    ) {
        lockoutTick?.let { handler.removeCallbacks(it) }
        input.isEnabled = false
        unlockButton.isEnabled = false
        error.visibility = View.VISIBLE

        val tick = object : Runnable {
            override fun run() {
                if (overlayView == null) return
                val remaining = AlbumLockManager.lockoutRemainingMs(albumName)
                if (remaining <= 0L) {
                    input.isEnabled = true
                    unlockButton.isEnabled = true
                    error.visibility = View.GONE
                    lockoutTick = null
                    focusInput(context, input)
                    return
                }
                val seconds = ((remaining + 999L) / 1000L).toInt()
                error.text = context.getString(R.string.album_lock_too_many_attempts, seconds)
                handler.postDelayed(this, 500L)
            }
        }
        lockoutTick = tick
        tick.run()
    }

    /** Treats the Back key on the overlay as Cancel. */
    private class BackInterceptLayout(
        context: Context,
        private val onBack: () -> Unit
    ) : FrameLayout(context) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) onBack()
                return true
            }
            return super.dispatchKeyEvent(event)
        }
    }
}
