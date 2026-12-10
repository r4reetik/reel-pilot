package com.r4reetik.reelpilot.ui.privacy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.r4reetik.reelpilot.data.PrefsRepository
import com.r4reetik.reelpilot.ui.ReelPilotWordmark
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
    Column(modifier, verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
        Text(
            title,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
        )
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
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    ReelPilotWordmark()
                    Text(
                        "Privacy",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onBack) { Text("Done") }
            }

            PrivacyCard {
                DisclosureContent()
            }

            PrivacyCard {
                Text(
                    "Privacy policy",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Reel Pilot collects no personal data. It has no internet permission, no " +
                        "analytics, no ads and no crash reporting. The only things it saves are your " +
                        "own settings on this device (control style, opacity, button position). " +
                        "Uninstalling the app removes them.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            PrivacyCard {
                Text(
                    if (consent) "You've agreed to this." else "You haven't agreed to this.",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    if (consent) {
                        "Withdrawing stops Reel Pilot immediately: it will read nothing and show " +
                            "nothing. To remove its access entirely, also switch it off in " +
                            "Accessibility settings."
                    } else {
                        "Reel Pilot stays completely inactive until you agree."
                    },
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(12.dp))
                if (consent) {
                    OutlinedButton(
                        onClick = { prefs.setConsentGiven(false) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Withdraw consent") }
                    TextButton(
                        onClick = { context.openAccessibilitySettings() },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Open Accessibility settings") }
                } else {
                    OutlinedButton(
                        onClick = { prefs.setConsentGiven(true) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("I agree") }
                }
            }
        }
    }
}

@Composable
private fun PrivacyCard(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(Modifier.padding(20.dp), content = content)
    }
}
