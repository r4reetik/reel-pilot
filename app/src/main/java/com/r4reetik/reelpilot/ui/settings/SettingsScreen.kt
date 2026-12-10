package com.r4reetik.reelpilot.ui.settings

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.r4reetik.reelpilot.BuildConfig
import com.r4reetik.reelpilot.data.PermissionStatus
import com.r4reetik.reelpilot.data.PrefsRepository
import com.r4reetik.reelpilot.ui.ReelPilotWordmark
import com.r4reetik.reelpilot.ui.theme.BrandPrimary
import com.r4reetik.reelpilot.ui.theme.GradientButton
import kotlin.math.roundToInt

private val HealthGreen = Color(0xFF22C55E)

// Warning amber. The bright one is only ~2.1:1 on white, so light surfaces get a darker
// shade (~5:1) that is still readable as text.
private val HealthAmberOnDark = Color(0xFFF59E0B)
private val HealthAmberOnLight = Color(0xFFB45309)

@Composable
private fun healthAmber(): Color =
    if (MaterialTheme.colorScheme.surface.luminance() > 0.5f) HealthAmberOnLight else HealthAmberOnDark

/**
 * Instagram-styled settings hub: setup health, the control style (on-screen controls
 * and/or volume keys), detect-posts, the overlay opacity sliders (with live
 * previews; shown only when on-screen controls are on), Privacy, and a version label
 * whose long-press opens the hidden diagnostics screen.
 */
@Composable
fun SettingsScreen(
    status: PermissionStatus,
    prefs: PrefsRepository,
    onOpenOnboarding: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenDiagnostics: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val detectPosts by prefs.detectPosts
    val unreactedOnly by prefs.unreactedOnly
    val overlayEnabled by prefs.overlayEnabled
    val volumeKeysEnabled by prefs.volumeKeysEnabled

    Surface(modifier = modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column {
                ReelPilotWordmark()
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            PermissionHealthCard(status = status, onOpenOnboarding = onOpenOnboarding)

            // ---- Control style ----------------------------------------------
            SettingsCard {
                SettingTitle("Controls")
                SettingSubtitle("Use either or both.")
                Spacer(Modifier.height(12.dp))
                SwitchRow(
                    title = "On-screen controls",
                    subtitle = "A play button in your chats, and a ‹ › pill while a shared reel is " +
                        "playing. Drag either to any edge.",
                    checked = overlayEnabled,
                    onCheckedChange = { prefs.setOverlayEnabled(it) },
                )
                Spacer(Modifier.height(16.dp))
                SwitchRow(
                    title = "Volume keys",
                    subtitle = "Nothing drawn over Instagram. Open a shared reel, then press Volume " +
                        "Down for the next one and Volume Up for the previous one. Hold a " +
                        "key to change the volume as usual.",
                    checked = volumeKeysEnabled,
                    onCheckedChange = { prefs.setVolumeKeysEnabled(it) },
                )
                if (!overlayEnabled && !volumeKeysEnabled) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Both are off, so there's no way to step through reels. Turn one on.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = healthAmber(),
                    )
                }
            }

            // ---- Detect posts toggle ----------------------------------------
            SettingsCard {
                SwitchRow(
                    title = "Detect posts",
                    subtitle = "Reels are always detected. Turn this on to also step through " +
                        "shared posts.",
                    checked = detectPosts,
                    onCheckedChange = { prefs.setDetectPosts(it) },
                )
            }

            // ---- Unreacted only toggle --------------------------------------
            SettingsCard {
                SwitchRow(
                    title = "Unreacted only",
                    subtitle = "In one-to-one chats, skip reels and posts you've already reacted " +
                        "to. Group chats always show everything — a reaction there " +
                        "could be anyone's.",
                    checked = unreactedOnly,
                    onCheckedChange = { prefs.setUnreactedOnly(it) },
                )
            }

            if (overlayEnabled) {
                // ---- Floating button opacity --------------------------------
                OpacityCard(
                    title = "Floating button opacity",
                    subtitle = "How solid the floating button looks.",
                    sliderLabel = "Floating button opacity",
                    stored = prefs.buttonAlpha,
                    onCommit = { prefs.setButtonAlpha(it) },
                ) { alpha -> FloatingButtonPreview(alpha = alpha) }

                // ---- Media control opacity ----------------------------------
                OpacityCard(
                    title = "Media control opacity",
                    subtitle = "How solid the playback pill looks.",
                    sliderLabel = "Media control opacity",
                    stored = prefs.pillAlpha,
                    onCommit = { prefs.setPillAlpha(it) },
                ) { alpha -> PillPreview(alpha = alpha) }
            }

            // ---- Privacy ------------------------------------------------------
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        SettingTitle("Privacy")
                        SettingSubtitle(
                            "What Reel Pilot reads and why, the privacy policy, and withdrawing consent. " +
                                "Not affiliated with Instagram or Meta.",
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    TextButton(
                        onClick = onOpenPrivacy,
                        modifier = Modifier.semantics { contentDescription = "View privacy policy" },
                    ) { Text("View") }
                }
            }

            Spacer(Modifier.height(8.dp))
            VersionLabel(versionName = BuildConfig.VERSION_NAME, onLongPress = onOpenDiagnostics)
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun PermissionHealthCard(status: PermissionStatus, onOpenOnboarding: () -> Unit) {
    val healthy = status.allRequiredGranted
    SettingsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(if (healthy) HealthGreen else healthAmber())
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                SettingTitle(if (healthy) "Reel Pilot is active" else "Setup incomplete")
                SettingSubtitle(
                    when {
                        healthy -> "Ready inside your Instagram chats."
                        !status.consentGiven -> "You haven't agreed to how Reel Pilot works, so it's inactive."
                        else -> "Reel Pilot is switched off in Accessibility settings, so it can't help yet."
                    },
                )
            }
        }
        if (!healthy) {
            Spacer(Modifier.height(16.dp))
            GradientButton(
                text = "Finish setup",
                onClick = onOpenOnboarding,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * The version label. Its long-press opens the hidden diagnostics screen; a plain tap does
 * nothing, so it exposes no click action — only a labelled long-click for TalkBack.
 */
@Composable
private fun VersionLabel(versionName: String, onLongPress: () -> Unit) {
    val haptics = LocalHapticFeedback.current
    val currentOnLongPress by rememberUpdatedState(onLongPress)
    Text(
        text = "Reel Pilot v$versionName",
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .pointerInput(Unit) {
                detectTapGestures(
                    onLongPress = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        currentOnLongPress()
                    },
                )
            }
            .semantics {
                onLongClick(label = "Open diagnostics") {
                    currentOnLongPress()
                    true
                }
            }
            .padding(vertical = 8.dp),
    )
}

/**
 * A setting row whose whole width toggles the switch, announced by TalkBack as one switch
 * labelled by [title] and [subtitle].
 */
@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = checked, role = Role.Switch, onValueChange = onCheckedChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            SettingTitle(title)
            SettingSubtitle(subtitle)
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(checkedTrackColor = BrandPrimary),
        )
    }
}

/**
 * An opacity setting with a live preview. While the slider is dragged the value lives
 * only here; it's written to prefs (disk + overlay) once, when the drag ends. [stored] is
 * read here, not by the caller, so a change only recomposes this card.
 */
@Composable
private fun OpacityCard(
    title: String,
    subtitle: String,
    sliderLabel: String,
    stored: State<Float>,
    onCommit: (Float) -> Unit,
    preview: @Composable (alpha: Float) -> Unit,
) {
    var dragValue by remember { mutableStateOf<Float?>(null) }
    val value = dragValue ?: stored.value
    SettingsCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SettingTitle(title)
                SettingSubtitle(subtitle)
            }
            Spacer(Modifier.width(12.dp))
            preview(value)
        }
        Spacer(Modifier.height(8.dp))
        OpacitySlider(
            value = value,
            label = sliderLabel,
            onValueChange = { dragValue = it },
            onValueChangeFinished = {
                dragValue?.let(onCommit)
                dragValue = null
            },
        )
    }
}

@Composable
private fun SettingsCard(content: @Composable ColumnScope.() -> Unit) {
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

@Composable
private fun OpacitySlider(
    value: Float,
    label: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
) {
    val percent = "${(value * 100).roundToInt()}%"
    // The card owns the value (the drag value, else the stored one); the state only mirrors it
    // so the thumb also follows a change made elsewhere. During a drag the two already agree.
    val state = remember { SliderState(value, /* steps: continuous */ 0, PrefsRepository.MIN_ALPHA..1f) }
    LaunchedEffect(value) { state.value = value }
    Column {
        Slider(
            state = state,
            onValueChange = {
                state.value = it
                onValueChange(it)
            },
            onValueChangeFinished = onValueChangeFinished,
            colors = SliderDefaults.colors(thumbColor = BrandPrimary, activeTrackColor = BrandPrimary),
            // Spoken as e.g. "Floating button opacity, 90%" — the same number as shown
            // below (TalkBack would otherwise give a percentage of the 25–100% range).
            modifier = Modifier.semantics {
                contentDescription = label
                stateDescription = percent
            },
        )
        Text(
            text = percent,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun StatusDot(color: Color) {
    Surface(modifier = Modifier.size(14.dp), shape = CircleShape, color = color) {}
}

@Composable
private fun SettingTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun SettingSubtitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
