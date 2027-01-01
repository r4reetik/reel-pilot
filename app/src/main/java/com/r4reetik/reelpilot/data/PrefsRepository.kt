package com.r4reetik.reelpilot.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.edit

/**
 * The app's only persistence layer — a thin SharedPreferences wrapper (no
 * DataStore / Room, by design). Each user-facing value is mirrored into a Compose
 * [State] so screens recompose on change; setters write through to disk
 * immediately so everything survives an app restart.
 *
 * Process-wide singleton (see [getInstance]) so the in-app UI, the overlay, and
 * the service all share one source of truth.
 */
class PrefsRepository private constructor(context: Context) {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ---- detectPosts: also step through shared posts (reels are always on) -----
    private val _detectPosts = mutableStateOf(prefs.getBoolean(KEY_DETECT_POSTS, DEFAULT_DETECT_POSTS))
    val detectPosts: State<Boolean> get() = _detectPosts

    /** Plain (non-Compose) read of [detectPosts] for the service/overlay. */
    val detectPostsEnabled: Boolean get() = _detectPosts.value

    fun setDetectPosts(value: Boolean) {
        _detectPosts.value = value
        prefs.edit { putBoolean(KEY_DETECT_POSTS, value) }
    }

    // ---- unreactedOnly: in one-to-one chats, skip items you've already reacted to --
    // Group chats are never filtered: a reaction there could be anyone's.
    private val _unreactedOnly = mutableStateOf(prefs.getBoolean(KEY_UNREACTED_ONLY, DEFAULT_UNREACTED_ONLY))
    val unreactedOnly: State<Boolean> get() = _unreactedOnly

    /** Plain (non-Compose) read of [unreactedOnly] for the service. */
    val unreactedOnlyEnabled: Boolean get() = _unreactedOnly.value

    fun setUnreactedOnly(value: Boolean) {
        _unreactedOnly.value = value
        prefs.edit { putBoolean(KEY_UNREACTED_ONLY, value) }
    }

    // ---- buttonAlpha: floating-button OPACITY (MIN_ALPHA..1f) ------------------
    // Clamped to [MIN_ALPHA] so the control can never become invisible while still
    // catching touches. Stored values from older versions (0..1) are clamped on read.
    private val _buttonAlpha = mutableFloatStateOf(readAlpha(KEY_BUTTON_ALPHA, DEFAULT_BUTTON_ALPHA))
    val buttonAlpha: State<Float> get() = _buttonAlpha

    /** Plain (non-Compose) read for the overlay. */
    val buttonAlphaValue: Float get() = _buttonAlpha.floatValue

    fun setButtonAlpha(value: Float) {
        val v = clampAlpha(value)
        _buttonAlpha.floatValue = v
        prefs.edit { putFloat(KEY_BUTTON_ALPHA, v) }
        notifyAlphaChanged()
    }

    // ---- barAlpha: control-bar OPACITY (MIN_ALPHA..1f) ------------------
    private val _barAlpha = mutableFloatStateOf(readAlpha(KEY_BAR_ALPHA, DEFAULT_BAR_ALPHA))
    val barAlpha: State<Float> get() = _barAlpha

    /** Plain (non-Compose) read for the overlay. */
    val barAlphaValue: Float get() = _barAlpha.floatValue

    fun setBarAlpha(value: Float) {
        val v = clampAlpha(value)
        _barAlpha.floatValue = v
        prefs.edit { putFloat(KEY_BAR_ALPHA, v) }
        notifyAlphaChanged()
    }

    private fun readAlpha(key: String, default: Float): Float = clampAlpha(prefs.getFloat(key, default))

    // ---- live alpha observation for the overlay (plain Views, not Compose) -----
    private val alphaListeners = java.util.concurrent.CopyOnWriteArraySet<() -> Unit>()
    fun addAlphaChangeListener(listener: () -> Unit) { alphaListeners.add(listener) }
    fun removeAlphaChangeListener(listener: () -> Unit) { alphaListeners.remove(listener) }
    private fun notifyAlphaChanged() { alphaListeners.forEach { it() } }

    // ---- control modes ---------------------------------------------------------
    // Two independent ways to drive navigation; either or both may be on:
    //  - overlayEnabled: the floating play button (in a chat) + control bar (in the
    //    fullscreen viewer).
    //  - volumeKeysEnabled: nothing drawn over Instagram — Volume Down / Up step to the
    //    next / previous shared reel while one opened from a chat is on screen.
    private val _overlayEnabled = mutableStateOf(prefs.getBoolean(KEY_OVERLAY_ENABLED, DEFAULT_OVERLAY_ENABLED))
    val overlayEnabled: State<Boolean> get() = _overlayEnabled
    val overlayEnabledValue: Boolean get() = _overlayEnabled.value

    fun setOverlayEnabled(value: Boolean) {
        _overlayEnabled.value = value
        prefs.edit { putBoolean(KEY_OVERLAY_ENABLED, value) }
        notifyControlsChanged()
    }

    private val _volumeKeysEnabled = mutableStateOf(prefs.getBoolean(KEY_VOLUME_KEYS, DEFAULT_VOLUME_KEYS))
    val volumeKeysEnabled: State<Boolean> get() = _volumeKeysEnabled
    val volumeKeysEnabledValue: Boolean get() = _volumeKeysEnabled.value

    fun setVolumeKeysEnabled(value: Boolean) {
        _volumeKeysEnabled.value = value
        prefs.edit { putBoolean(KEY_VOLUME_KEYS, value) }
        notifyControlsChanged()
    }

    // ---- prominent-disclosure consent (Google Play accessibility policy) -------
    // The service stays completely inert — reads nothing, draws nothing, injects
    // nothing — until the user has affirmatively accepted the in-app disclosure.
    // Withdrawing consent here immediately makes it inert again.
    private val _consentGiven = mutableStateOf(prefs.getBoolean(KEY_CONSENT, false))
    val consentGiven: State<Boolean> get() = _consentGiven
    val consentGivenValue: Boolean get() = _consentGiven.value

    fun setConsentGiven(value: Boolean) {
        _consentGiven.value = value
        prefs.edit { putBoolean(KEY_CONSENT, value) }
        notifyControlsChanged()
    }

    /** Fired when a control mode or consent changes, so the service/overlay re-evaluate. */
    private val controlsListeners = java.util.concurrent.CopyOnWriteArraySet<() -> Unit>()
    fun addControlsChangeListener(listener: () -> Unit) { controlsListeners.add(listener) }
    fun removeControlsChangeListener(listener: () -> Unit) { controlsListeners.remove(listener) }
    private fun notifyControlsChanged() { controlsListeners.forEach { it() } }

    // ---- restrictedSettingsAcknowledged: onboarding progress -------------------
    // "Allow restricted settings" can't be read programmatically, so we persist
    // the user's manual acknowledgement to drive the onboarding step state.
    private val _restrictedAck = mutableStateOf(prefs.getBoolean(KEY_RESTRICTED_ACK, false))
    val restrictedSettingsAcknowledged: State<Boolean> get() = _restrictedAck
    fun setRestrictedSettingsAcknowledged(value: Boolean) {
        _restrictedAck.value = value
        prefs.edit { putBoolean(KEY_RESTRICTED_ACK, value) }
    }

    // ---- floating controls' remembered resting position -------------------------
    // Written by the overlay when a drag ends. Stored as the screen EDGE the controls rest
    // against plus the vertical position as a FRACTION of the screen height, so it stays
    // valid when the screen size changes (rotation, folding, resolution). Not observed by
    // Compose.

    /** True = left edge, false = right edge, null = never moved (the overlay's default). */
    val buttonOnLeft: Boolean?
        get() = if (prefs.contains(KEY_BUTTON_ON_LEFT)) prefs.getBoolean(KEY_BUTTON_ON_LEFT, false) else null

    /** Top of the control as a fraction (0..1) of the screen height, or null if never moved. */
    val buttonYFraction: Float?
        get() = if (prefs.contains(KEY_BUTTON_Y_FRACTION)) {
            prefs.getFloat(KEY_BUTTON_Y_FRACTION, 0f).coerceIn(0f, 1f)
        } else {
            null
        }

    /** Persist the resting position; also drops the legacy absolute-pixel keys it supersedes. */
    fun setButtonPosition(onLeft: Boolean, yFraction: Float) {
        prefs.edit {
            putBoolean(KEY_BUTTON_ON_LEFT, onLeft)
            putFloat(KEY_BUTTON_Y_FRACTION, yFraction.coerceIn(0f, 1f))
            remove(KEY_BUTTON_POS_X)
            remove(KEY_BUTTON_POS_Y)
        }
    }

    /**
     * Resting position saved by versions up to 1.5.0 as absolute window pixels
     * ([POSITION_UNSET] = none). Read only to migrate it to [setButtonPosition].
     */
    val legacyButtonPosX: Int get() = prefs.getInt(KEY_BUTTON_POS_X, POSITION_UNSET)
    val legacyButtonPosY: Int get() = prefs.getInt(KEY_BUTTON_POS_Y, POSITION_UNSET)

    companion object {
        const val POSITION_UNSET = -1

        /**
         * Lowest opacity the overlay controls can be set to. Below this they'd be close to
         * invisible yet still intercept taps meant for Instagram.
         */
        const val MIN_ALPHA = 0.25f

        fun clampAlpha(value: Float): Float = value.coerceIn(MIN_ALPHA, 1f)

        private const val PREFS_NAME = "reel_pilot_prefs"

        private const val KEY_DETECT_POSTS = "detect_posts"
        private const val KEY_UNREACTED_ONLY = "unreacted_only"
        private const val KEY_BUTTON_ALPHA = "button_alpha"
        private const val KEY_BAR_ALPHA = "pill_alpha" // its name up to 1.5.0; kept, or the setting would be lost
        private const val KEY_RESTRICTED_ACK = "restricted_settings_acknowledged"
        private const val KEY_BUTTON_POS_X = "button_pos_x"
        private const val KEY_BUTTON_POS_Y = "button_pos_y"
        private const val KEY_BUTTON_ON_LEFT = "button_on_left"
        private const val KEY_BUTTON_Y_FRACTION = "button_y_fraction"
        private const val KEY_OVERLAY_ENABLED = "overlay_enabled"
        private const val KEY_VOLUME_KEYS = "volume_keys_enabled"
        private const val KEY_CONSENT = "accessibility_disclosure_accepted"

        private const val DEFAULT_OVERLAY_ENABLED = true
        private const val DEFAULT_VOLUME_KEYS = false
        private const val DEFAULT_DETECT_POSTS = true
        private const val DEFAULT_UNREACTED_ONLY = false
        private const val DEFAULT_BUTTON_ALPHA = 0.9f
        private const val DEFAULT_BAR_ALPHA = 0.95f

        @Volatile
        private var INSTANCE: PrefsRepository? = null

        fun getInstance(context: Context): PrefsRepository =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: PrefsRepository(context).also { INSTANCE = it }
            }
    }
}
