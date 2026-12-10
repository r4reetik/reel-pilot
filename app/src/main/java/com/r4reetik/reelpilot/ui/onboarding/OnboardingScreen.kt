package com.r4reetik.reelpilot.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.r4reetik.reelpilot.data.OnboardingStep
import com.r4reetik.reelpilot.data.PermissionStatus
import com.r4reetik.reelpilot.data.PermissionStatusProvider
import com.r4reetik.reelpilot.data.PrefsRepository
import com.r4reetik.reelpilot.ui.ReelPilotWordmark
import com.r4reetik.reelpilot.ui.privacy.DisclosureContent
import com.r4reetik.reelpilot.ui.theme.GradientButton

/**
 * Instagram-styled onboarding step stack. [status] is re-evaluated on ON_RESUME by the
 * caller, so returning from system settings updates these cards automatically. The
 * first unmet step is highlighted and scrolled into view.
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

    // Cards present, in order (the restricted step is omitted for Play installs).
    val steps = buildList {
        add(OnboardingStep.DISCLOSURE)
        if (!fromPlay) add(OnboardingStep.RESTRICTED_SETTINGS)
        add(OnboardingStep.ACCESSIBILITY)
        add(OnboardingStep.READY)
    }
    fun numberOf(step: OnboardingStep) = steps.indexOf(step) + 1

    val listState = rememberLazyListState()
    // Item 0 is the header; the steps follow. While the first step (the disclosure) is
    // current — a fresh install — stay at the top so the header stays in view.
    LaunchedEffect(current) {
        val stepIndex = steps.indexOf(current)
        if (stepIndex > 0) listState.animateScrollToItem(stepIndex + 1)
    }

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding(),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { OnboardingHeader() }

            // ---- Prominent disclosure + consent --------------------------------
            item {
                StepCard(
                    index = numberOf(OnboardingStep.DISCLOSURE),
                    title = "How Reel Pilot works",
                    state = stepStateOf(OnboardingStep.DISCLOSURE, current, consentDone),
                ) {
                    if (current == OnboardingStep.DISCLOSURE) {
                        DisclosureContent()
                        Spacer(Modifier.height(16.dp))
                        GradientButton(
                            text = "Agree",
                            onClick = {
                                declined = false
                                prefs.setConsentGiven(true)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        TextButton(onClick = { declined = true }, modifier = Modifier.fillMaxWidth()) {
                            Text("No thanks")
                        }
                        if (declined) {
                            StepText(
                                "No problem — Reel Pilot can't work without this, so it will stay " +
                                    "inactive. Tap Agree whenever you're ready.",
                            )
                        }
                    } else {
                        StepText("You agreed to how Reel Pilot reads Instagram's screen. Review it any time in Settings → Privacy.")
                    }
                }
            }

            // ---- Restricted settings (sideloaded installs only) ------------------
            if (!fromPlay) {
                item {
                    StepCard(
                        index = numberOf(OnboardingStep.RESTRICTED_SETTINGS),
                        title = "Allow restricted settings",
                        state = stepStateOf(OnboardingStep.RESTRICTED_SETTINGS, current, restrictedDone),
                    ) {
                        StepText(
                            "Because Reel Pilot was installed outside the Play Store, Android greys " +
                                "out its accessibility toggle until you allow restricted settings. " +
                                "It only takes a moment:",
                        )
                        Spacer(Modifier.height(12.dp))
                        WalkthroughStep(1, "Open Reel Pilot's App info (button below).")
                        WalkthroughStep(2, "Tap the ⋮ menu in the top-right corner.")
                        WalkthroughStep(3, "Tap “Allow restricted settings” and confirm.")

                        if (current == OnboardingStep.RESTRICTED_SETTINGS) {
                            Spacer(Modifier.height(16.dp))
                            GradientButton(
                                text = "Open App info",
                                onClick = { context.openAppDetailsSettings() },
                                modifier = Modifier.fillMaxWidth(),
                            )
                            TextButton(
                                onClick = { prefs.setRestrictedSettingsAcknowledged(true) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text("I've allowed it — continue")
                            }
                        }
                    }
                }
            }

            // ---- Enable the accessibility service -------------------------------
            item {
                StepCard(
                    index = numberOf(OnboardingStep.ACCESSIBILITY),
                    title = "Turn on Reel Pilot",
                    state = stepStateOf(OnboardingStep.ACCESSIBILITY, current, accessibilityDone),
                ) {
                    StepText(
                        "Open Accessibility settings, find “Reel Pilot” in the list, and switch it " +
                            "on. It only works inside Instagram.",
                    )
                    if (current == OnboardingStep.ACCESSIBILITY) {
                        Spacer(Modifier.height(16.dp))
                        GradientButton(
                            text = "Open Accessibility settings",
                            onClick = { context.openAccessibilitySettings() },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(8.dp))
                        StepText(
                            "Can't switch it on? If your phone has Advanced Protection turned on, " +
                                "Android only allows dedicated assistive apps to use Accessibility.",
                        )
                    }
                }
            }

            // ---- Ready -------------------------------------------------------------
            item {
                val readyState = stepStateOf(OnboardingStep.READY, current, done = false)
                StepCard(
                    index = numberOf(OnboardingStep.READY),
                    title = "You're all set",
                    state = readyState,
                ) {
                    if (readyState == StepState.CURRENT) {
                        StepText(
                            "Open any Instagram chat and tap the floating play button, or open a " +
                                "shared reel yourself. Choose on-screen controls or volume keys in Settings.",
                        )
                        Spacer(Modifier.height(16.dp))
                        GradientButton(
                            text = "Go to settings",
                            onClick = onFinished,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        StepText("Finish the steps above and you'll be ready to go.")
                    }
                }
            }
        }
    }
}

@Composable
private fun OnboardingHeader() {
    Column(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
        ReelPilotWordmark(fontSize = 30.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            text = "A quick one-time setup. Each step updates automatically as you complete it.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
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
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}
