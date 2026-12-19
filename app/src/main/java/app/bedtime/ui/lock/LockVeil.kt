package app.bedtime.ui.lock

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.ViewTreeObserver
import android.view.WindowManager
import app.bedtime.data.Problems

/**
 * Lightweight, non-focusable, non-touchable [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY]
 * solid-colour curtain kept pre-drawn at `alpha = 0f` while awake and flipped to `alpha = 1f` at
 * `ACTION_SCREEN_OFF`.
 *
 * Because the surface is already allocated and painted before sleep, flipping `alpha = 1f` covers
 * Android's default lock screen (layer 17) from layer 30 at 0 ms on wake while `LockScreenActivity`
 * stays closed during sleep (preventing Android 17's screen-off fingerprint black screen) and opens
 * cleanly on wake underneath the curtain.
 */
internal class LockVeil(
    private val service: AccessibilityService,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val autoHide = Runnable { hide() }

    private var windowManager: WindowManager? = null
    private var view: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var attached = false
    private var initialDrawDone = false

    private var shown = false
    private var dozeHidden = false
    private var currentColor = 0xFF0E0D0C.toInt()

    /** Attaches the curtain while awake (invisible, pass-through) so its surface buffer is drawn before sleep. */
    fun attach(color: Int) {
        if (attached) {
            updateColor(color)
            return
        }
        currentColor = color
        val windowContext: Context = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val dm = service.getSystemService(DisplayManager::class.java)
            val display = dm?.getDisplay(Display.DEFAULT_DISPLAY)
            if (display != null) {
                runCatching { service.createWindowContext(display, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY, null) }
                    .getOrDefault(service)
            } else {
                service
            }
        } else {
            service
        }
        val lp = buildParams(alpha = INITIAL_PREDRAW_ALPHA)
        val curtain = View(windowContext).apply { setBackgroundColor(color) }

        val primaryWm = windowContext.getSystemService(WindowManager::class.java)
        val fallbackWm = service.getSystemService(WindowManager::class.java)
        var boundWm: WindowManager? = null
        if (primaryWm != null && runCatching { primaryWm.addView(curtain, lp) }.isSuccess) {
            boundWm = primaryWm
        } else if (fallbackWm != null) {
            Problems.attempt("staging the lock screen curtain") {
                fallbackWm.addView(curtain, lp)
                boundWm = fallbackWm
            }
        }
        if (boundWm == null) return

        windowManager = boundWm
        view = curtain
        params = lp
        attached = true
        schedulePredrawDrop(curtain)
    }

    /** Keeps the pre-drawn hidden surface synced if the user changes their lock screen background colour. */
    fun updateColor(color: Int) {
        if (currentColor == color) return
        currentColor = color
        val v = view ?: return
        v.setBackgroundColor(color)
        if (attached && !shown) {
            initialDrawDone = false
            syncAlpha()
            schedulePredrawDrop(v)
        }
    }

    /** Screen just went off: flip the already-drawn background layer to alpha 1f before sleep. */
    fun armForSleep(color: Int) {
        handler.removeCallbacks(autoHide)
        if (!attached) attach(color) else updateColor(color)
        shown = true
        dozeHidden = false
        syncAlpha()
    }

    /** Screen just woke locked (or logo-gated): keep the curtain up with a failsafe timeout while LockScreenActivity draws. */
    fun showWithTimeout(color: Int, timeoutMs: Long = 1_200L) {
        handler.removeCallbacks(autoHide)
        if (!attached) attach(color) else updateColor(color)
        shown = true
        dozeHidden = false
        syncAlpha()
        handler.postDelayed(autoHide, timeoutMs)
    }

    /** Keeps Always-On Display untouched while the display is dozing. */
    fun setDozeHidden(hidden: Boolean) {
        if (dozeHidden == hidden) return
        dozeHidden = hidden
        syncAlpha()
    }

    /** Drops the curtain to alpha 0f while keeping its surface warm for the next sleep. */
    fun hide() {
        handler.removeCallbacks(autoHide)
        shown = false
        dozeHidden = false
        syncAlpha()
    }

    fun destroy() {
        handler.removeCallbacksAndMessages(null)
        shown = false
        dozeHidden = false
        val v = view
        val wm = windowManager
        view = null
        windowManager = null
        params = null
        attached = false
        if (v != null && wm != null) {
            runCatching { wm.removeViewImmediate(v) }
        }
    }

    private fun schedulePredrawDrop(v: View) {
        var drawn = false
        val listener = object : ViewTreeObserver.OnDrawListener {
            override fun onDraw() {
                if (drawn) return
                drawn = true
                v.post {
                    if (v.viewTreeObserver.isAlive) v.viewTreeObserver.removeOnDrawListener(this)
                }
                v.postOnAnimation {
                    initialDrawDone = true
                    syncAlpha()
                }
            }
        }
        v.viewTreeObserver.addOnDrawListener(listener)
        v.postInvalidateOnAnimation()
    }

    private fun syncAlpha() {
        val wm = windowManager ?: return
        val v = view ?: return
        val lp = params ?: return
        if (!attached) return
        val targetAlpha = when {
            shown && !dozeHidden -> 1f
            !initialDrawDone -> INITIAL_PREDRAW_ALPHA
            else -> 0f
        }
        if (lp.alpha != targetAlpha) {
            lp.alpha = targetAlpha
            runCatching { wm.updateViewLayout(v, lp) }
        }
    }

    private fun buildParams(alpha: Float): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            this.alpha = alpha
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

    private companion object {
        const val INITIAL_PREDRAW_ALPHA = 0.004f
    }
}
