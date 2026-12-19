package app.bedtime.ui.lock

import android.accessibilityservice.AccessibilityService
import android.app.ActivityOptions
import android.app.KeyguardManager
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.MediaStore
import android.view.ContextThemeWrapper
import android.view.Display
import android.view.Gravity
import android.view.ViewTreeObserver
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.OnBackPressedDispatcherOwner
import androidx.activity.setViewTreeOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import app.bedtime.R
import app.bedtime.apps.AppCatalog
import app.bedtime.data.GESTURE_CAMERA
import app.bedtime.data.Problems
import app.bedtime.data.LockNotification
import app.bedtime.data.LockNotifications
import app.bedtime.data.NoteAction
import app.bedtime.service.BlockerService
import app.bedtime.ui.components.ProvideAppIcons
import app.bedtime.ui.minimal.LocalOverlayModalHost
import app.bedtime.ui.minimal.OverlayModalHost
import app.bedtime.ui.minimal.OverlayModalLayer
import app.bedtime.ui.theme.BedtimeTheme
import kotlinx.coroutines.delay

/**
 * Hosts digital refuge's lock screen directly inside a [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY]
 * window instead of a `showWhenLocked` Activity.
 *
 * Because no Activity occludes Android's Keyguard (`mKeyguardOccluded` stays false):
 * - Screen-off side-fingerprint unlock uses Android's native path with zero Android 17 black screen.
 * - Android keeps the side fingerprint sensor listening even while you are looking at refuge's lock screen.
 * - Pre-drawing the background canvas at `alpha = 0f` while awake and flipping `alpha = 1f` on screen-off
 *   places layer 30 above Keyguard (layer 17) before wake so Android's default lock screen doesn't flash.
 */
internal class LockScreenOverlay(
    private val service: BlockerService,
) : LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner, OnBackPressedDispatcherOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    private val savedStateController = SavedStateRegistryController.create(this)
    private val store = ViewModelStore()
    override val onBackPressedDispatcher = OnBackPressedDispatcher()

    override val lifecycle: Lifecycle get() = lifecycleRegistry
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry
    override val viewModelStore: ViewModelStore get() = store

    private val mainHandler = Handler(Looper.getMainLooper())
    private val modalHost = OverlayModalHost()

    private var windowManager: WindowManager? = null
    private var composeView: ComposeView? = null
    private var params: WindowManager.LayoutParams? = null
    private var attached = false
    private var initialDrawDone = false

    /** True from SCREEN_OFF staging until hidden on unlock/dismiss; keeps layer 30 opaque over Keyguard. */
    private var armed = false
    /** True while actively hidden for Android's PIN/pattern bouncer so cancel can restore us. */
    private var inBouncer = false
    /** True while the display is in DOZE/AoD so Always-On Display stays visible. */
    private var dozeHidden = false

    /** Whether full [LockScreen] UI is composed (false while asleep or hidden -> zero battery/CPU work). */
    private var contentActive by mutableStateOf(false)
    /** Lock screen background colour kept pre-drawn on the hidden surface for instant 0 ms staging. */
    private var bgColorArgb by mutableLongStateOf(0xFF0E0D0CL)
    private var requireLogo by mutableStateOf(false)
    private val blackout = mutableStateOf(false)
    private val boxOpen = mutableStateOf(false)

    val isActive: Boolean get() = armed || contentActive
    val isGating: Boolean get() = (armed || contentActive) && requireLogo && !inBouncer

    init {
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        lifecycleRegistry.currentState = Lifecycle.State.CREATED
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    if (modalHost.dismissTop()) return
                    if (boxOpen.value) {
                        boxOpen.value = false
                    }
                }
            },
        )
    }

    /** Attaches the pre-drawn overlay window while awake (invisible, non-touchable) so its surface is ready before sleep. */
    fun attach(initialBg: Long) {
        if (attached) {
            updateBackground(initialBg)
            return
        }
        bgColorArgb = initialBg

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
        val themedContext = ContextThemeWrapper(windowContext, R.style.Theme_Bedtime)
        val lp = buildParams(alpha = INITIAL_PREDRAW_ALPHA, touchable = false, focusable = false)

        val view = ComposeView(themedContext).apply {
            setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
            setViewTreeLifecycleOwner(this@LockScreenOverlay)
            setViewTreeSavedStateRegistryOwner(this@LockScreenOverlay)
            setViewTreeViewModelStoreOwner(this@LockScreenOverlay)
            setViewTreeOnBackPressedDispatcherOwner(this@LockScreenOverlay)
            setContent {
                BedtimeTheme {
                    ProvideAppIcons {
                        CompositionLocalProvider(LocalOverlayModalHost provides modalHost) {
                            // Keep focusability synced with open sheets / quick-note / text input.
                            val wantsFocus = contentActive && (modalHost.needsFocus || boxOpen.value)
                            LaunchedEffect(wantsFocus, armed, contentActive, inBouncer, dozeHidden) {
                                syncWindowLayout()
                            }
                            // Safety poll while awake & unlocked (normal mode): never linger if USER_PRESENT is missed.
                            LaunchedEffect(contentActive, requireLogo) {
                                while (contentActive && !requireLogo) {
                                    delay(300)
                                    val awake = service.getSystemService(PowerManager::class.java)?.isInteractive == true
                                    val locked = service.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
                                    if (awake && !locked) {
                                        hide()
                                        service.passLockGate()
                                        break
                                    }
                                }
                            }
                            Box(Modifier.fillMaxSize().background(Color(bgColorArgb))) {
                                if (contentActive) {
                                    LockScreen(
                                        onOpen = ::openPhone,
                                        onOpenApp = ::openApp,
                                        onOpenNotification = ::openNotification,
                                        onAct = ::act,
                                        onFinish = ::hide,
                                        onLightBackground = ::applySystemBarAppearance,
                                        onScreenOff = ::screenOff,
                                        onConfirmed = ::unlockActLock,
                                        onOpenRoute = { route -> unlockThen { service.startActivity(app.bedtime.MainActivity.intent(service, route)) } },
                                        onOpenIntent = { intent -> unlockThen { runCatching { service.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } } },
                                        boxOpen = boxOpen,
                                        onShade = ::openShade,
                                    )
                                    OverlayModalLayer(modalHost)
                                    if (blackout.value) {
                                        Box(
                                            Modifier
                                                .fillMaxSize()
                                                .background(Color.Black)
                                                .pointerInput(Unit) { detectTapGestures { blackout.value = false } },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        val primaryWm = windowContext.getSystemService(WindowManager::class.java)
        val fallbackWm = service.getSystemService(WindowManager::class.java)
        var boundWm: WindowManager? = null
        if (primaryWm != null && runCatching { primaryWm.addView(view, lp) }.isSuccess) {
            boundWm = primaryWm
        } else if (fallbackWm != null) {
            Problems.attempt("showing the lock screen") {
                fallbackWm.addView(view, lp)
                boundWm = fallbackWm
            }
        }
        if (boundWm == null) return

        windowManager = boundWm
        composeView = view
        params = lp
        attached = true
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED

        schedulePredrawDrop(view)
    }

    private fun schedulePredrawDrop(view: ComposeView) {
        var drawn = false
        val listener = object : ViewTreeObserver.OnDrawListener {
            override fun onDraw() {
                if (drawn) return
                drawn = true
                view.post {
                    if (view.viewTreeObserver.isAlive) view.viewTreeObserver.removeOnDrawListener(this)
                }
                view.postOnAnimation {
                    initialDrawDone = true
                    syncWindowLayout()
                }
            }
        }
        view.viewTreeObserver.addOnDrawListener(listener)
        view.postInvalidateOnAnimation()
    }

    /** Keeps the pre-drawn hidden surface colour synced with the user's chosen lock screen background. */
    fun updateBackground(bgArgb: Long) {
        if (bgColorArgb == bgArgb) return
        bgColorArgb = bgArgb
        val view = composeView ?: return
        if (attached && !isActive) {
            initialDrawDone = false
            syncWindowLayout()
            schedulePredrawDrop(view)
        }
    }

    /**
     * Screen just turned off: flip our already-drawn background layer to alpha 1f at layer 30 so
     * waking locked never flashes Android's default lock screen, while keeping Compose idle during sleep.
     */
    fun showForSleep(bgArgb: Long, requireLogoMode: Boolean) {
        if (!attached) attach(bgArgb)
        bgColorArgb = bgArgb
        requireLogo = requireLogoMode
        armed = true
        inBouncer = false
        dozeHidden = false
        blackout.value = false
        boxOpen.value = false
        modalHost.clearAll()
        // Keep full widget UI unmounted while asleep (0 battery drain + no stale sleep clock on frame 0);
        // our pre-drawn solid background covers Keyguard at 0 ms and full widgets mount on wake.
        contentActive = false
        syncWindowLayout()
    }

    /** Hides during Always-On Display doze so AoD stays untouched, restoring when truly off or awake. */
    fun setDozeHidden(hidden: Boolean) {
        if (dozeHidden == hidden) return
        dozeHidden = hidden
        syncWindowLayout()
    }

    /** Screen just woke (`STATE_ON` / `ACTION_SCREEN_ON`): mount live widgets if locked (or logo-gated), else hide. */
    fun onScreenWake(bgArgb: Long, shouldShow: Boolean, requireLogoMode: Boolean) {
        val locked = service.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        if (!shouldShow || (!locked && (!requireLogoMode || !armed))) {
            hide()
            return
        }
        if (!attached) attach(bgArgb)
        bgColorArgb = bgArgb
        requireLogo = requireLogoMode
        armed = true
        dozeHidden = false
        if (!inBouncer) {
            LockNotifications.refresh()
            contentActive = true
        }
        syncWindowLayout()
    }

    /** Hides the overlay cleanly (alpha 0f, non-touchable, non-focusable) while keeping its surface warm. */
    fun hide() {
        armed = false
        inBouncer = false
        dozeHidden = false
        contentActive = false
        blackout.value = false
        boxOpen.value = false
        modalHost.clearAll()
        syncWindowLayout()
    }

    /** Temporarily steps aside while Android's PIN/pattern bouncer is open so the user can enter credentials. */
    private fun hideForBouncer() {
        inBouncer = true
        boxOpen.value = false
        modalHost.clearAll()
        syncWindowLayout()
    }

    private fun restoreFromBouncer() {
        inBouncer = false
        val locked = service.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        if (locked || requireLogo) {
            armed = true
            contentActive = true
        } else {
            hide()
        }
        syncWindowLayout()
    }

    private fun syncWindowLayout() {
        val wm = windowManager ?: return
        val view = composeView ?: return
        val lp = params ?: return
        if (!attached) return

        val showing = (armed || contentActive) && !inBouncer && !dozeHidden
        val wantsFocus = showing && contentActive && (modalHost.needsFocus || boxOpen.value)
        val targetAlpha = when {
            showing -> 1f
            !initialDrawDone -> INITIAL_PREDRAW_ALPHA
            else -> 0f
        }
        val targetFlags = BASE_FLAGS or
            (if (!showing) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0) or
            (if (!wantsFocus) WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE else 0)

        if (lp.alpha != targetAlpha || lp.flags != targetFlags) {
            lp.alpha = targetAlpha
            lp.flags = targetFlags
            runCatching { wm.updateViewLayout(view, lp) }
        }
    }

    private fun buildParams(alpha: Float, touchable: Boolean, focusable: Boolean): WindowManager.LayoutParams {
        val flags = BASE_FLAGS or
            (if (!touchable) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0) or
            (if (!focusable) WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE else 0)
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT,
        ).apply {
            this.alpha = alpha
            gravity = Gravity.TOP or Gravity.START
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                fitInsetsTypes = 0
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
    }

    private fun applySystemBarAppearance(light: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val controller = composeView?.windowInsetsController ?: return
        val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        controller.setSystemBarsAppearance(if (light) mask else 0, mask)
    }

    private fun openShade() {
        val locked = service.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        val action = if (locked) {
            AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
        } else {
            AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
        }
        if (service.performGlobalAction(action)) {
            hide()
            if (!locked) service.passLockGate()
        }
    }

    private fun openPhone() {
        val keyguard = service.getSystemService(KeyguardManager::class.java)
        if (keyguard == null || !keyguard.isKeyguardLocked) {
            hide()
            service.passLockGate()
            return
        }
        LockUnlockActivity.launch(
            service,
            backgroundColor = bgColorArgb.toInt(),
            onReady = { hideForBouncer() },
            onSucceeded = {
                hide()
                service.passLockGate()
            },
            onCancelled = { restoreFromBouncer() },
            onError = { hide() },
        )
    }

    private fun openApp(target: String) {
        val keyguard = service.getSystemService(KeyguardManager::class.java)
        if (target == GESTURE_CAMERA) {
            val locked = keyguard?.isKeyguardLocked == true
            val action = if (locked) MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA_SECURE else MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
            hide()
            if (!locked) service.passLockGate()
            runCatching { service.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            return
        }
        unlockThen { AppCatalog.launch(service, target) }
    }

    private fun openNotification(key: String) {
        val note = LockNotifications.current.value.firstOrNull { it.key == key } ?: return openPhone()
        unlockThen {
            val sent = note.contentIntent?.let { intent -> runCatching { intent.send(service, 0, null, null, null, null, sendOptions()) }.isSuccess }
            if (sent != true) AppCatalog.launch(service, note.packageName)
            if (note.autoCancel) LockNotifications.cancel(key)
        }
    }

    private fun act(note: LockNotification, action: NoteAction, reply: String?) {
        val send = {
            val sent = LockNotifications.action(note.key, action.index)?.let { a ->
                val fill = Intent()
                val inputs = a.remoteInputs
                if (reply != null && inputs != null) {
                    RemoteInput.addResultsToIntent(inputs, fill, Bundle().apply { inputs.forEach { putCharSequence(it.resultKey, reply) } })
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) RemoteInput.setResultsSource(fill, RemoteInput.SOURCE_FREE_FORM_INPUT)
                }
                runCatching { a.actionIntent.send(service, 0, fill, null, null, null, sendOptions()) }.isSuccess
            } == true
            if (sent && reply != null) LockNotifications.answered(note, reply)
            if (action.isMarkRead) LockNotifications.dismiss(note)
            Toast.makeText(service, if (!sent) "that didn't go through" else if (reply != null) "sent" else "done", Toast.LENGTH_SHORT).show()
        }
        if (action.needsUnlock) unlockActLock(send) else send()
    }

    private fun screenOff() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)) return
        }
        blackout.value = true
    }

    private fun unlockActLock(action: () -> Unit) {
        val keyguard = service.getSystemService(KeyguardManager::class.java)
        if (keyguard == null || !keyguard.isKeyguardLocked) {
            action()
            return
        }
        LockUnlockActivity.launch(
            service,
            backgroundColor = bgColorArgb.toInt(),
            onReady = { hideForBouncer() },
            onSucceeded = {
                action()
                val locked = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                    service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN)
                if (!locked) hide()
            },
            onCancelled = { restoreFromBouncer() },
            onError = { restoreFromBouncer() },
        )
    }

    private fun unlockThen(action: () -> Unit) {
        val keyguard = service.getSystemService(KeyguardManager::class.java)
        if (keyguard == null || !keyguard.isKeyguardLocked) {
            hide()
            service.passLockGate()
            action()
            return
        }
        LockUnlockActivity.launch(
            service,
            backgroundColor = bgColorArgb.toInt(),
            onReady = { hideForBouncer() },
            onSucceeded = {
                hide()
                service.passLockGate()
                action()
            },
            onCancelled = { restoreFromBouncer() },
            onError = { hide() },
        )
    }

    private fun sendOptions(): Bundle? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ActivityOptions.makeBasic()
                .setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
                .toBundle()
        } else {
            null
        }

    fun destroy() {
        mainHandler.removeCallbacksAndMessages(null)
        armed = false
        inBouncer = false
        dozeHidden = false
        contentActive = false
        modalHost.clearAll()
        val view = composeView
        val wm = windowManager
        composeView = null
        windowManager = null
        params = null
        attached = false
        if (view != null && wm != null) {
            runCatching { wm.removeViewImmediate(view) }
        }
        if (lifecycleRegistry.currentState != Lifecycle.State.DESTROYED) {
            lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        }
        store.clear()
    }

    private companion object {
        const val INITIAL_PREDRAW_ALPHA = 0.004f
        const val BASE_FLAGS =
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
    }
}
