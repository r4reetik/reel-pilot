package com.r4reetik.reelpilot.data

import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.text.TextUtils
import com.r4reetik.reelpilot.service.ReelPilotAccessibilityService

/**
 * What Reel Pilot needs before it can work: the user's affirmative consent to the
 * in-app accessibility disclosure, and the accessibility service switched on. No
 * runtime or special permissions are involved (the controls are accessibility
 * overlays, so "draw over other apps" isn't needed).
 */
data class PermissionStatus(
    val consentGiven: Boolean,
    val accessibilityEnabled: Boolean,
) {
    /** Everything required is in place — the app is functional. */
    val allRequiredGranted: Boolean get() = consentGiven && accessibilityEnabled
}

/** The onboarding flow, in order. */
enum class OnboardingStep {
    /** Prominent disclosure + affirmative consent (Google Play accessibility policy). */
    DISCLOSURE,

    /** Sideloaded installs only: Android greys out the toggle until this is allowed. */
    RESTRICTED_SETTINGS,
    ACCESSIBILITY,
    READY,
}

/**
 * Side-effect-free status checks that can be called at any moment (e.g. re-evaluated
 * on ON_RESUME after the user returns from system settings).
 */
object PermissionStatusProvider {

    private const val PLAY_STORE_PACKAGE = "com.android.vending"

    /**
     * Is Reel Pilot's accessibility service currently enabled? Read from the secure
     * setting (the same list the system maintains), matched by component.
     */
    fun isAccessibilityServiceEnabled(context: Context): Boolean {
        val expected = ComponentName(context, ReelPilotAccessibilityService::class.java)
        val enabledServices = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ) ?: return false

        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabledServices)
        while (splitter.hasNext()) {
            val component = ComponentName.unflattenFromString(splitter.next())
            if (component == expected) return true
        }
        return false
    }

    /**
     * Installed by Google Play? Play installs never hit Android's "restricted settings"
     * block (that only applies to sideloaded apps), so onboarding skips that step.
     */
    fun isInstalledFromPlay(context: Context): Boolean = runCatching {
        context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName ==
            PLAY_STORE_PACKAGE
    }.getOrDefault(false)

    /** Combined snapshot. */
    fun status(context: Context): PermissionStatus = PermissionStatus(
        consentGiven = PrefsRepository.getInstance(context).consentGivenValue,
        accessibilityEnabled = isAccessibilityServiceEnabled(context),
    )

    /**
     * The first step the user still needs to complete. [restrictedAcknowledged] is the
     * user's manual confirmation of the "Allow restricted settings" step (not
     * programmatically detectable); it's skipped entirely for Play installs, and is
     * implicitly done once the accessibility service is on.
     */
    fun firstUnmetStep(
        status: PermissionStatus,
        restrictedAcknowledged: Boolean,
        installedFromPlay: Boolean,
    ): OnboardingStep = when {
        !status.consentGiven -> OnboardingStep.DISCLOSURE
        !status.accessibilityEnabled && !installedFromPlay && !restrictedAcknowledged ->
            OnboardingStep.RESTRICTED_SETTINGS
        !status.accessibilityEnabled -> OnboardingStep.ACCESSIBILITY
        else -> OnboardingStep.READY
    }
}
