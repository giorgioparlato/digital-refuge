package app.bedtime.ui.lock

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.core.content.ContextCompat

/**
 * Opaque background-matched helper launched ONLY on demand when the user explicitly taps to unlock
 * (or taps an app/notification/habit that requires authentication) while locked under [LockScreenOverlay].
 *
 * Waits until the window is focused (or resumed) before calling [KeyguardManager.requestDismissKeyguard]
 * so Android reliably opens the PIN/pattern prompt instead of rejecting an unattached window, and always
 * closes on [Intent.ACTION_SCREEN_OFF] so it is never alive while sleeping.
 */
class LockUnlockActivity : ComponentActivity() {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var requested = false
    private var retried = false
    private var finished = false
    private var receiverRegistered = false

    private val resumeFallback = Runnable {
        if (!requested && !finished) triggerDismiss()
    }

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            takePending()
            finishCleanly()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bg = intent.getIntExtra(EXTRA_BG, 0xFF0E0D0C.toInt())
        window.setBackgroundDrawable(ColorDrawable(bg))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        enableEdgeToEdge()
        setContentView(View(this).apply { setBackgroundColor(bg) })
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true

        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard == null || !keyguard.isKeyguardLocked) {
            val cb = takePending()
            cb?.onReady?.invoke()
            cb?.onSucceeded?.invoke()
            finishCleanly()
        }
    }

    override fun onResume() {
        super.onResume()
        if (!requested && !finished) {
            mainHandler.removeCallbacks(resumeFallback)
            mainHandler.postDelayed(resumeFallback, 150L)
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && !requested && !finished) {
            mainHandler.removeCallbacks(resumeFallback)
            triggerDismiss()
        }
    }

    private fun triggerDismiss() {
        if (finished) return
        requested = true
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard == null || !keyguard.isKeyguardLocked) {
            val cb = takePending()
            cb?.onReady?.invoke()
            cb?.onSucceeded?.invoke()
            finishCleanly()
            return
        }
        // Drop the accessibility overlay right as we summon the PIN/pattern bouncer so Android's
        // original lock screen never flashes in between and the PIN pad is unobstructed.
        pending?.onReady?.invoke()
        keyguard.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    val cb = takePending()
                    cb?.onSucceeded?.invoke()
                    finishCleanly()
                }

                override fun onDismissCancelled() {
                    val cb = takePending()
                    cb?.onCancelled?.invoke()
                    finishCleanly()
                }

                override fun onDismissError() {
                    if (!retried && !finished) {
                        retried = true
                        mainHandler.postDelayed({
                            if (!finished) triggerDismiss()
                        }, 120L)
                        return
                    }
                    val cb = takePending()
                    cb?.onError?.invoke()
                    finishCleanly()
                }
            },
        )
    }

    private fun finishCleanly() {
        if (finished) return
        finished = true
        mainHandler.removeCallbacksAndMessages(null)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(false)
        }
        finish()
        @Suppress("DEPRECATION")
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            overridePendingTransition(0, 0)
        }
    }

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        if (receiverRegistered) {
            unregisterReceiver(screenOff)
            receiverRegistered = false
        }
        val leftover = takePending()
        if (leftover != null) {
            if (getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true) {
                leftover.onCancelled()
            } else {
                leftover.onSucceeded()
            }
        }
        super.onDestroy()
    }

    internal class Pending(
        val onReady: () -> Unit,
        val onSucceeded: () -> Unit,
        val onCancelled: () -> Unit,
        val onError: () -> Unit,
    )

    companion object {
        private const val EXTRA_BG = "bg"

        @Volatile
        private var pending: Pending? = null

        private fun takePending(): Pending? {
            val current = pending
            pending = null
            return current
        }

        internal fun launch(
            context: Context,
            backgroundColor: Int,
            onReady: () -> Unit,
            onSucceeded: () -> Unit,
            onCancelled: () -> Unit,
            onError: () -> Unit,
        ) {
            pending = Pending(onReady, onSucceeded, onCancelled, onError)
            val intent = Intent(context, LockUnlockActivity::class.java)
                .putExtra(EXTRA_BG, backgroundColor)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            runCatching { context.startActivity(intent) }.onFailure {
                pending = null
                onError()
            }
        }
    }
}
