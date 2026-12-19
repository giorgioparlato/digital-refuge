package app.bedtime.ui.lock

import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.core.content.ContextCompat

/**
 * Tiny translucent activity launched ONLY on demand when the user explicitly taps to unlock (or taps
 * an app/notification/habit that requires authentication) while the phone is locked under [LockScreenOverlay].
 * Never staged while sleeping, so keyguard is never occluded during screen-off fingerprint unlock.
 */
class LockUnlockActivity : ComponentActivity() {
    private var finished = false
    private var receiverRegistered = false

    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            finishCleanly(cancelled = false, error = false)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        ContextCompat.registerReceiver(this, screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        receiverRegistered = true

        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard == null || !keyguard.isKeyguardLocked) {
            val cb = takePending()
            cb?.onSucceeded?.invoke()
            finishCleanly(cancelled = false, error = false)
            return
        }
        keyguard.requestDismissKeyguard(
            this,
            object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() {
                    val cb = takePending()
                    cb?.onSucceeded?.invoke()
                    finishCleanly(cancelled = false, error = false)
                }

                override fun onDismissCancelled() {
                    val cb = takePending()
                    cb?.onCancelled?.invoke()
                    finishCleanly(cancelled = true, error = false)
                }

                override fun onDismissError() {
                    val cb = takePending()
                    cb?.onError?.invoke()
                    finishCleanly(cancelled = false, error = true)
                }
            },
        )
    }

    private fun finishCleanly(cancelled: Boolean, error: Boolean) {
        if (finished) return
        finished = true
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
        if (receiverRegistered) {
            unregisterReceiver(screenOff)
            receiverRegistered = false
        }
        // If destroyed unexpectedly before any callback ran, restore the overlay if still locked.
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
        val onSucceeded: () -> Unit,
        val onCancelled: () -> Unit,
        val onError: () -> Unit,
    )

    companion object {
        @Volatile
        private var pending: Pending? = null

        private fun takePending(): Pending? {
            val current = pending
            pending = null
            return current
        }

        internal fun launch(
            context: Context,
            onSucceeded: () -> Unit,
            onCancelled: () -> Unit,
            onError: () -> Unit,
        ) {
            pending = Pending(onSucceeded, onCancelled, onError)
            val intent = Intent(context, LockUnlockActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION)
            runCatching { context.startActivity(intent) }.onFailure {
                pending = null
                onError()
            }
        }
    }
}
