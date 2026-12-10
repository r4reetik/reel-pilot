package com.r4reetik.reelpilot.ui.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.r4reetik.reelpilot.BuildConfig
import com.r4reetik.reelpilot.data.AppState
import com.r4reetik.reelpilot.ui.ReelPilotWordmark
import com.r4reetik.reelpilot.ui.theme.BrandPrimary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Hidden diagnostics screen (Phase 6), reached by long-pressing the version label in
 * Settings — the deliberate gesture that keeps it out of the way in normal use while
 * remaining available on the installed (release) app for field maintenance.
 *
 * It is the primary tool for fixing Instagram-UI breakage: capture the current
 * Instagram screen, read the tree dump to find what IG renamed, and confirm against
 * the Matcher report. The step-by-step update workflow is in docs/INSTAGRAM_UI.md; the
 * ids live in [com.r4reetik.reelpilot.instagram.IgIds].
 */
@Composable
fun DiagnosticsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current

    var treeDump by remember { mutableStateOf(AppState.lastTreeDump) }
    var matcherReport by remember { mutableStateOf(AppState.lastMatcherReport) }
    var treeXml by remember { mutableStateOf(AppState.lastTreeXml) }
    var recentScans by remember { mutableStateOf(AppState.diagnosticsSnapshot()) }

    // The capture runs after the user switches to Instagram (this activity is then
    // stopped), so re-read the results from AppState whenever we come back to front.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                treeDump = AppState.lastTreeDump
                matcherReport = AppState.lastMatcherReport
                treeXml = AppState.lastTreeXml
                recentScans = AppState.diagnosticsSnapshot()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
                        text = "Diagnostics",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                TextButton(onClick = onBack) { Text("Done") }
            }

            DiagCard {
                SectionTitle("Capture")
                SectionSubtitle(
                    "Tap, then switch to the Instagram screen you want to inspect " +
                        "within ${CAPTURE_DELAY_MS / 1000} seconds. Come back here to read " +
                        "the tree dump and matcher report below.",
                )
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = { captureAfterDelay(context) },
                        modifier = Modifier.weight(1f),
                    ) { Text("Capture Instagram screen") }
                }
            }

            DumpCard(
                title = "Tree dump",
                subtitle = "The live view hierarchy. Find the node Instagram renamed here.",
                content = treeDump,
                onCopy = { copyToClipboard(context, "Reel Pilot tree dump", it) },
            )

            DumpCard(
                title = "Matcher report",
                subtitle = "What detection makes of the captured screen.",
                content = matcherReport,
                onCopy = { copyToClipboard(context, "Reel Pilot matcher report", it) },
            )

            DiagCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        SectionTitle("For a bug report")
                        SectionSubtitle(
                            "The captured screen's layout as XML, with every text and description " +
                                "removed (only their lengths remain). Attach it to an " +
                                "\u201cInstagram changed its layout\u201d issue.",
                        )
                    }
                    treeXml?.let { xml ->
                        TextButton(onClick = { copyToClipboard(context, "Reel Pilot layout capture", xml) }) { Text("Copy") }
                    }
                }
            }

            DiagCard {
                SectionTitle("Recent scans")
                SectionSubtitle("The latest detection events (newest at the bottom).")
                Spacer(Modifier.height(12.dp))
                if (recentScans.isEmpty()) {
                    SectionSubtitle("No scans recorded yet.")
                } else {
                    val scansText = remember(recentScans) {
                        recentScans.joinToString("\n") {
                            "${timeFormat.format(Date(it.timeMillis))}  ${it.message}"
                        }
                    }
                    MonospaceBlock(text = scansText)
                }
            }

            if (BuildConfig.DEBUG) {
                BoundingBoxCard()
            }

            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun BoundingBoxCard() {
    val enabled by AppState.debugBoundingBox.collectAsState()
    DiagCard {
        // The whole row is one switch for TalkBack, labelled by its title and subtitle.
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .toggleable(
                    value = enabled,
                    role = Role.Switch,
                    onValueChange = { AppState.setDebugBoundingBox(it) },
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                SectionTitle("Bounding box (dev)")
                SectionSubtitle(
                    "While inside a thread, draw a box around the media the app " +
                        "considers current (cursor, else anchor). Debug builds only.",
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = enabled,
                onCheckedChange = null,
                colors = SwitchDefaults.colors(checkedTrackColor = BrandPrimary),
            )
        }
    }
}

@Composable
private fun DumpCard(
    title: String,
    subtitle: String,
    content: String?,
    onCopy: (String) -> Unit,
) {
    DiagCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionTitle(title)
                SectionSubtitle(subtitle)
            }
            if (!content.isNullOrEmpty()) {
                TextButton(onClick = { onCopy(content) }) { Text("Copy") }
            }
        }
        Spacer(Modifier.height(12.dp))
        if (content.isNullOrEmpty()) {
            SectionSubtitle("Nothing captured yet — use “Capture Instagram screen”.")
        } else {
            MonospaceBlock(text = content)
        }
    }
}

/**
 * A bounded, both-axis-scrollable monospace block (fixed height so it nests inside the page
 * scroll). Lines are laid out lazily — a tree dump can run to thousands of lines, far too
 * much for one Text.
 */
@Composable
private fun MonospaceBlock(text: String) {
    val lines = remember(text) { text.lines() }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .height(280.dp)
                .horizontalScroll(rememberScrollState()),
            contentPadding = PaddingValues(12.dp),
        ) {
            items(lines) { line ->
                Text(
                    text = line,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    softWrap = false,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun DiagCard(content: @Composable ColumnScope.() -> Unit) {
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
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface,
    )
}

@Composable
private fun SectionSubtitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.US)
private const val CAPTURE_DELAY_MS = 4000L

/** Toast a prompt, then after a short delay capture diagnostics off the now-foreground IG screen. */
private fun captureAfterDelay(context: Context) {
    val service = AppState.service
    if (service == null) {
        Toast.makeText(context, "Service not connected", Toast.LENGTH_SHORT).show()
        return
    }
    Toast.makeText(context, "Switch to Instagram now…", Toast.LENGTH_SHORT).show()
    Handler(Looper.getMainLooper()).postDelayed({ service.captureDiagnostics() }, CAPTURE_DELAY_MS)
}

private fun copyToClipboard(context: Context, label: String, text: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager ?: return
    clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
    Toast.makeText(context, "Copied to clipboard", Toast.LENGTH_SHORT).show()
}
