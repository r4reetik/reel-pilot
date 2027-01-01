package com.r4reetik.reelpilot.ui.settings

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.r4reetik.reelpilot.BuildConfig
import com.r4reetik.reelpilot.data.PermissionStatus
import com.r4reetik.reelpilot.data.PrefsRepository
import com.r4reetik.reelpilot.ui.components.LinkRow
import com.r4reetik.reelpilot.ui.components.OpacitySlider
import com.r4reetik.reelpilot.ui.components.RowRule
import com.r4reetik.reelpilot.ui.components.RowText
import com.r4reetik.reelpilot.ui.components.ScreenHeader
import com.r4reetik.reelpilot.ui.components.Section
import com.r4reetik.reelpilot.ui.components.SignButton
import com.r4reetik.reelpilot.ui.components.StopSign
import com.r4reetik.reelpilot.ui.components.SwitchRow
import com.r4reetik.reelpilot.ui.components.percent

/**
 * Settings hub: whether setup is complete, the control style (on-screen controls and/or volume
 * keys), what to step through, how solid the floating controls are (shown only while they're
 * on), Privacy, and a version label whose long-press opens the hidden diagnostics screen.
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
        ) {
            ScreenHeader("Settings")
            Spacer(Modifier.height(8.dp))
            SetupStatus(status = status, onOpenOnboarding = onOpenOnboarding)
            Spacer(Modifier.height(28.dp))

            Section("Controls") {
                SwitchRow(
                    title = "On-screen controls",
                    text = "A play button in your chats, and a ← → bar while a shared reel is " +
                        "playing. Drag either to any edge.",
                    checked = overlayEnabled,
                    onCheckedChange = { prefs.setOverlayEnabled(it) },
                )
                RowRule()
                SwitchRow(
                    title = "Volume keys",
                    text = "Nothing drawn over Instagram. Open a shared reel, then press Volume " +
                        "Down for the next one and Volume Up for the previous one. Hold a " +
                        "key to change the volume as usual.",
                    checked = volumeKeysEnabled,
                    onCheckedChange = { prefs.setVolumeKeysEnabled(it) },
                )
                if (!overlayEnabled && !volumeKeysEnabled) {
                    StopSign("Both are off", "There's no way to step through reels. Turn one on.")
                }
            }
            Spacer(Modifier.height(28.dp))

            Section("Reels and posts") {
                SwitchRow(
                    title = "Detect posts",
                    text = "Reels are always detected. Turn this on to also step through " +
                        "shared posts.",
                    checked = detectPosts,
                    onCheckedChange = { prefs.setDetectPosts(it) },
                )
                RowRule()
                SwitchRow(
                    title = "Unreacted only",
                    text = "In one-to-one chats, skip reels and posts you've already reacted " +
                        "to. Group chats always show everything — a reaction there " +
                        "could be anyone's.",
                    checked = unreactedOnly,
                    onCheckedChange = { prefs.setUnreactedOnly(it) },
                )
            }
            Spacer(Modifier.height(28.dp))

            if (overlayEnabled) {
                Section("Opacity") {
                    Text(
                        "How solid the floating controls look over light and dark screens.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OpacitySetting(
                        title = "Play button",
                        sliderLabel = "Play button opacity",
                        stored = prefs.buttonAlpha,
                        onCommit = { prefs.setButtonAlpha(it) },
                    ) { alpha -> FloatingButtonPreview(alpha) }
                    OpacitySetting(
                        title = "Control bar",
                        sliderLabel = "Control bar opacity",
                        stored = prefs.barAlpha,
                        onCommit = { prefs.setBarAlpha(it) },
                    ) { alpha -> ControlBarPreview(alpha) }
                }
                Spacer(Modifier.height(28.dp))
            }

            Section("Privacy") {
                LinkRow(
                    title = "What Reel Pilot reads, and why",
                    text = "The privacy policy, and how to withdraw your consent. " +
                        "Not affiliated with Instagram or Meta.",
                    onClick = onOpenPrivacy,
                )
                RowRule()
            }

            VersionLabel(versionName = BuildConfig.VERSION_NAME, onLongPress = onOpenDiagnostics)
        }
    }
}

/** One quiet line while everything works. A red sign and the way to fix it when it doesn't. */
@Composable
private fun SetupStatus(status: PermissionStatus, onOpenOnboarding: () -> Unit) {
    if (status.allRequiredGranted) {
        RowText("Reel Pilot is active", "Ready inside your Instagram chats.")
        return
    }
    Spacer(Modifier.height(8.dp))
    StopSign(
        title = "Setup isn't finished",
        text = if (status.consentGiven) {
            "Reel Pilot is switched off in Accessibility settings, so it can't help yet."
        } else {
            "You haven't agreed to how Reel Pilot works, so it's inactive."
        },
    )
    Spacer(Modifier.height(12.dp))
    SignButton(text = "Finish setup", onClick = onOpenOnboarding, leads = true)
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
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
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
            .padding(vertical = 16.dp),
    )
}

/**
 * An opacity setting with a live preview. While the slider is dragged the value lives
 * only here; it's written to prefs (disk + overlay) once, when the drag ends. [stored] is
 * read here, not by the caller, so a change only recomposes this setting.
 */
@Composable
private fun OpacitySetting(
    title: String,
    sliderLabel: String,
    stored: State<Float>,
    onCommit: (Float) -> Unit,
    preview: @Composable (alpha: Float) -> Unit,
) {
    var dragValue by remember { mutableStateOf<Float?>(null) }
    val value = dragValue ?: stored.value
    Column(Modifier.padding(top = 18.dp)) {
        // The slider below says all of this to TalkBack.
        Row(Modifier.clearAndSetSemantics {}) {
            Text(
                title,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onBackground,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                percent(value),
                style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onBackground,
            )
        }
        Spacer(Modifier.height(8.dp))
        LightAndDark { preview(value) }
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
