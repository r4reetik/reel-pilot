package com.r4reetik.reelpilot.ui.onboarding

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.r4reetik.reelpilot.data.OnboardingStep
import com.r4reetik.reelpilot.data.PermissionStatus
import com.r4reetik.reelpilot.data.PermissionStatusProvider
import com.r4reetik.reelpilot.data.PrefsRepository
import com.r4reetik.reelpilot.ui.components.LinkButton
import com.r4reetik.reelpilot.ui.components.PlainButton
import com.r4reetik.reelpilot.ui.components.ScreenHeader
import com.r4reetik.reelpilot.ui.components.SignButton
import com.r4reetik.reelpilot.ui.privacy.DisclosureContent
import kotlin.math.roundToInt

/**
 * The onboarding step stack. [status] is re-evaluated on ON_RESUME by the
 * caller, so returning from system settings updates the list automatically. The first
 * unmet step is the only one open, and it's scrolled into view.
 *
 * Step 1 is the prominent disclosure Google Play requires before an app sends the user
 * to Accessibility settings: it explains what is read and why, and needs an explicit
 * "Agree". The "Allow restricted settings" step only exists for sideloaded installs —
 * Android never restricts apps installed from Google Play.
 */
@Composable
fun OnboardingScreen(
    status: PermissionStatus,
    prefs: PrefsRepository,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val restrictedAck by prefs.restrictedSettingsAcknowledged
    val fromPlay = remember { PermissionStatusProvider.isInstalledFromPlay(context) }
    val current = remember(status, restrictedAck, fromPlay) {
        PermissionStatusProvider.firstUnmetStep(status, restrictedAck, fromPlay)
    }
    var declined by rememberSaveable { mutableStateOf(false) }

    val consentDone = status.consentGiven
    val restrictedDone = status.accessibilityEnabled || restrictedAck
    val accessibilityDone = status.accessibilityEnabled

    // Steps present, in order (the restricted step is omitted for Play installs).
    val steps = buildList {
        add(OnboardingStep.DISCLOSURE)
        if (!fromPlay) add(OnboardingStep.RESTRICTED_SETTINGS)
        add(OnboardingStep.ACCESSIBILITY)
        add(OnboardingStep.READY)
    }
    fun numberOf(step: OnboardingStep) = steps.indexOf(step) + 1

    val scroll = rememberScrollState()
    var currentTop by remember { mutableIntStateOf(0) }
    // While the first step (the disclosure) is current — a fresh install — stay at the top so
    // the header stays in view.
    LaunchedEffect(current) {
        if (steps.indexOf(current) > 0) {
            withFrameNanos {} // the step that was open has just closed: let that be laid out
            scroll.animateScrollTo(currentTop)
        }
    }

    /** A step of the list, in its current state. */
    @Composable
    fun Step(step: OnboardingStep, title: String, done: Boolean, body: @Composable ColumnScope.() -> Unit) {
        StepCard(
            index = numberOf(step),
            title = title,
            state = stepStateOf(step, current, done),
            modifier = if (step == current) {
                Modifier.onPlaced { currentTop = it.positionInParent().y.roundToInt() }
            } else {
                Modifier
            },
            body = body,
        )
    }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(scroll)
                .padding(20.dp),
        ) {
            OnboardingHeader(step = numberOf(current), of = steps.size)

            // ---- Prominent disclosure + consent --------------------------------
            Step(OnboardingStep.DISCLOSURE, "How Reel Pilot works", done = consentDone) {
                DisclosureContent()
                Spacer(Modifier.height(20.dp))
                SignButton(
                    text = "Agree",
                    onClick = {
                        declined = false
                        prefs.setConsentGiven(true)
                    },
                )
                Spacer(Modifier.height(10.dp))
                PlainButton(text = "No thanks", onClick = { declined = true })
                if (declined) {
                    Spacer(Modifier.height(12.dp))
                    StepText(
                        "No problem — Reel Pilot can't work without this, so it will stay " +
                            "inactive. Tap Agree whenever you're ready.",
                    )
                }
            }

            // ---- Restricted settings (sideloaded installs only) ------------------
            if (!fromPlay) {
                Step(OnboardingStep.RESTRICTED_SETTINGS, "Allow restricted settings", done = restrictedDone) {
                    StepText(
                        "Because Reel Pilot was installed outside the Play Store, Android greys " +
                            "out its accessibility toggle until you allow restricted settings. " +
                            "It only takes a moment:",
                    )
                    Spacer(Modifier.height(12.dp))
                    WalkthroughStep(1, "Open Reel Pilot's App info (button below).")
                    WalkthroughStep(2, "Tap the ⋮ menu in the top-right corner.")
                    WalkthroughStep(3, "Tap “Allow restricted settings” and confirm.")

                    Spacer(Modifier.height(16.dp))
                    SignButton(
                        text = "Open App info",
                        onClick = { context.openAppDetailsSettings() },
                        leads = true,
                    )
                    Spacer(Modifier.height(4.dp))
                    LinkButton(
                        text = "I've allowed it, continue",
                        onClick = { prefs.setRestrictedSettingsAcknowledged(true) },
                    )
                }
            }

            // ---- Enable the accessibility service -------------------------------
            Step(OnboardingStep.ACCESSIBILITY, "Turn on Reel Pilot", done = accessibilityDone) {
                StepText(
                    "Open Accessibility settings, find “Reel Pilot” in the list, and switch it " +
                        "on. It only works inside Instagram.",
                )
                Spacer(Modifier.height(16.dp))
                SignButton(
                    text = "Open Accessibility settings",
                    onClick = { context.openAccessibilitySettings() },
                    leads = true,
                )
                Spacer(Modifier.height(12.dp))
                StepText(
                    "Can't switch it on? If your phone has Advanced Protection turned on, " +
                        "Android only allows dedicated assistive apps to use Accessibility.",
                )
            }

            // ---- Ready -------------------------------------------------------------
            Step(OnboardingStep.READY, "You're all set", done = false) {
                StepText(
                    "Open any Instagram chat and tap the floating play button, or open a " +
                        "shared reel yourself. Choose on-screen controls or volume keys in Settings.",
                )
                Spacer(Modifier.height(16.dp))
                SignButton(text = "Go to settings", onClick = onFinished, leads = true)
            }
        }
    }
}

@Composable
private fun OnboardingHeader(step: Int, of: Int) {
    Column(Modifier.padding(bottom = 24.dp)) {
        ScreenHeader("Set up")
        Spacer(Modifier.height(8.dp))
        StepText("Step $step of $of. Each step updates automatically as you complete it.")
    }
}

@Composable
private fun StepText(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun WalkthroughStep(number: Int, text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = "$number.",
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
