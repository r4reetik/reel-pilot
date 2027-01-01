package com.r4reetik.reelpilot.ui.privacy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.r4reetik.reelpilot.data.PrefsRepository
import com.r4reetik.reelpilot.ui.components.LinkButton
import com.r4reetik.reelpilot.ui.components.PlainButton
import com.r4reetik.reelpilot.ui.components.Section
import com.r4reetik.reelpilot.ui.components.SubScreenHeader
import com.r4reetik.reelpilot.ui.onboarding.openAccessibilitySettings

/**
 * The prominent disclosure Google Play requires for an app that uses the Accessibility
 * API without being an assistive tool. It must appear in the normal flow (onboarding,
 * before the user is sent to Accessibility settings), describe the data accessed and
 * how it's used, and require an affirmative action. The same text is reachable later
 * from Settings → Privacy, where consent can be withdrawn.
 *
 * Keep this in sync with docs/privacy-policy.html and the Play Console declaration.
 */
@Composable
fun DisclosureContent(modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(
            "Reel Pilot uses Android's Accessibility service. Here's exactly what that means.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
        DisclosurePoint(
            "What it reads",
            "Only while Instagram is open: the screen of a direct-message chat, to find the " +
                "reels and posts other people shared with you and any reaction on them, and " +
                "which reel is open in Instagram's full-screen viewer.",
        )
        DisclosurePoint(
            "What it does",
            "When you tap the play button, Next or Previous, it taps and scrolls inside " +
                "Instagram for you to open the next shared reel. It never likes, comments, " +
                "follows, sends messages or changes your settings, and it never acts on its own.",
        )
        DisclosurePoint(
            "Volume keys (optional, off by default)",
            "If you turn on volume-key controls, it also notices Volume Up/Down presses while " +
                "a reel from a chat is on screen. It does not see anything you type.",
        )
        DisclosurePoint(
            "Your data",
            "Everything stays on your phone. Nothing is recorded, stored or shared — Reel " +
                "Pilot has no internet access, so it cannot send anything anywhere.",
        )
        Text(
            "You can review this or withdraw your consent at any time in Settings → Privacy. " +
                "Reel Pilot is not affiliated with Instagram or Meta.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DisclosurePoint(title: String, body: String) {
    Column {
        Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(2.dp))
        Text(body, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * Settings → Privacy: the disclosure again, the privacy-policy summary, and the ability
 * to withdraw consent (which makes the service inert immediately) or re-consent.
 */
@Composable
fun PrivacyScreen(prefs: PrefsRepository, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val consent by prefs.consentGiven
    BackHandler(onBack = onBack)

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            SubScreenHeader("Privacy", onBack)

            DisclosureContent()

            Section("Privacy policy") {
                SectionText(
                    "Reel Pilot collects no personal data. It has no internet permission, no " +
                        "analytics, no ads and no crash reporting. The only things it saves are your " +
                        "own settings on this device (control style, opacity, button position). " +
                        "Uninstalling the app removes them.",
                )
            }

            Section(if (consent) "You've agreed to this" else "You haven't agreed to this") {
                SectionText(
                    if (consent) {
                        "Withdrawing stops Reel Pilot immediately: it will read nothing and show " +
                            "nothing. To remove its access entirely, also switch it off in " +
                            "Accessibility settings."
                    } else {
                        "Reel Pilot stays completely inactive until you agree."
                    },
                )
                Spacer(Modifier.height(16.dp))
                if (consent) {
                    PlainButton(text = "Withdraw consent", onClick = { prefs.setConsentGiven(false) })
                    Spacer(Modifier.height(4.dp))
                    LinkButton(text = "Open Accessibility settings", onClick = { context.openAccessibilitySettings() })
                } else {
                    PlainButton(text = "I agree", onClick = { prefs.setConsentGiven(true) })
                }
            }
        }
    }
}

@Composable
private fun SectionText(text: String) {
    Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
