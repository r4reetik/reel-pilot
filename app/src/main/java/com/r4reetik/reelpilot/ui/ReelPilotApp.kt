package com.r4reetik.reelpilot.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.r4reetik.reelpilot.data.PermissionStatus
import com.r4reetik.reelpilot.data.PermissionStatusProvider
import com.r4reetik.reelpilot.data.PrefsRepository
import com.r4reetik.reelpilot.ui.diagnostics.DiagnosticsScreen
import com.r4reetik.reelpilot.ui.onboarding.OnboardingScreen
import com.r4reetik.reelpilot.ui.privacy.PrivacyScreen
import com.r4reetik.reelpilot.ui.settings.SettingsScreen

/**
 * App root. Combines live consent (a Compose state, so tapping Agree advances
 * onboarding instantly) with the accessibility-service check (re-read on every
 * ON_RESUME, so returning from system settings refreshes the screens), and does the
 * lightweight onboarding ⇄ settings ⇄ privacy ⇄ diagnostics routing.
 *
 * Routing is plain state — no Navigation-Compose dependency.
 */
@Composable
fun ReelPilotApp(prefs: PrefsRepository) {
    val context = LocalContext.current

    var accessibilityEnabled by remember {
        mutableStateOf(PermissionStatusProvider.isAccessibilityServiceEnabled(context))
    }
    val consentGiven by prefs.consentGiven
    val status = PermissionStatus(consentGiven = consentGiven, accessibilityEnabled = accessibilityEnabled)

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                accessibilityEnabled = PermissionStatusProvider.isAccessibilityServiceEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Start destination decided once from the initial status; thereafter the user
    // (or onboarding completion) drives it. Survives configuration changes.
    var showOnboarding by rememberSaveable { mutableStateOf(!status.allRequiredGranted) }
    // Onboarding reopened from Settings ("Finish setup"): Back returns to Settings rather
    // than leaving the app (a first-run onboarding has nothing to go back to).
    var onboardingFromSettings by rememberSaveable { mutableStateOf(false) }
    var showPrivacy by rememberSaveable { mutableStateOf(false) }
    // Hidden diagnostics route, reached only via the version-label long-press.
    var showDiagnostics by rememberSaveable { mutableStateOf(false) }

    when {
        showOnboarding -> {
            BackHandler(enabled = onboardingFromSettings) {
                showOnboarding = false
                onboardingFromSettings = false
            }
            OnboardingScreen(
                status = status,
                prefs = prefs,
                onFinished = {
                    showOnboarding = false
                    onboardingFromSettings = false
                },
            )
        }
        showPrivacy -> PrivacyScreen(prefs = prefs, onBack = { showPrivacy = false })
        showDiagnostics -> DiagnosticsScreen(onBack = { showDiagnostics = false })
        else -> SettingsScreen(
            status = status,
            prefs = prefs,
            onOpenOnboarding = {
                onboardingFromSettings = true
                showOnboarding = true
            },
            onOpenPrivacy = { showPrivacy = true },
            onOpenDiagnostics = { showDiagnostics = true },
        )
    }
}
