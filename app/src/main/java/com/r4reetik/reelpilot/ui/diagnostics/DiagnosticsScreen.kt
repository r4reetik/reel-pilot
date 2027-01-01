package com.r4reetik.reelpilot.ui.diagnostics

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.r4reetik.reelpilot.BuildConfig
import com.r4reetik.reelpilot.data.AppState
import com.r4reetik.reelpilot.ui.components.LinkButton
import com.r4reetik.reelpilot.ui.components.Section
import com.r4reetik.reelpilot.ui.components.SignButton
import com.r4reetik.reelpilot.ui.components.SubScreenHeader
import com.r4reetik.reelpilot.ui.components.SwitchRow
import com.r4reetik.reelpilot.ui.theme.PanelShape
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Hidden diagnostics screen, reached by long-pressing the version label in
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
            verticalArrangement = Arrangement.spacedBy(28.dp),
        ) {
            SubScreenHeader("Diagnostics", onBack)

            Section("Capture") {
                SectionSubtitle(
                    "Tap, then switch to the Instagram screen you want to inspect " +
                        "within ${CAPTURE_DELAY_MS / 1000} seconds. Come back here to read " +
                        "the tree dump and matcher report below.",
                )
                Spacer(Modifier.height(12.dp))
                SignButton(text = "Capture Instagram screen", onClick = { captureAfterDelay(context) })
            }

            DumpSection(
                title = "Tree dump",
                subtitle = "The live view hierarchy. Find the node Instagram renamed here.",
                content = treeDump,
                onCopy = { copyToClipboard(context, "Reel Pilot tree dump", it) },
            )

            DumpSection(
                title = "Matcher report",
                subtitle = "What detection makes of the captured screen.",
                content = matcherReport,
                onCopy = { copyToClipboard(context, "Reel Pilot matcher report", it) },
            )

            Section("For a bug report") {
                SectionSubtitle(
                    "The captured screen's layout as XML, with every text and description " +
                        "removed (only their lengths remain). Attach it to an " +
                        "\u201cInstagram changed its layout\u201d issue.",
                )
                treeXml?.let { xml ->
                    LinkButton("Copy layout", { copyToClipboard(context, "Reel Pilot layout capture", xml) })
                }
            }

            Section("Recent scans") {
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
                BoundingBoxSection()
            }
        }
    }
}

@Composable
private fun BoundingBoxSection() {
    val enabled by AppState.debugBoundingBox.collectAsState()
    Section("Debug build") {
        SwitchRow(
            title = "Bounding box",
            text = "While inside a thread, draw a box around the media the app " +
                "considers current (cursor, else anchor).",
            checked = enabled,
            onCheckedChange = { AppState.setDebugBoundingBox(it) },
        )
    }
}

@Composable
private fun DumpSection(
    title: String,
    subtitle: String,
    content: String?,
    onCopy: (String) -> Unit,
) {
    Section(title) {
        SectionSubtitle(subtitle)
        if (content.isNullOrEmpty()) {
            Spacer(Modifier.height(12.dp))
            SectionSubtitle("Nothing captured yet — use “Capture Instagram screen”.")
        } else {
            LinkButton("Copy ${title.lowercase(Locale.US)}", { onCopy(content) })
            MonospaceBlock(text = content)
        }
    }
}

/**
 * A monospace block that scrolls both ways, of a fixed height so it nests inside the page's own
 * scroll. One Text holds it all: a whole Instagram screen is a few hundred lines.
 */
@Composable
private fun MonospaceBlock(text: String) {
    Text(
        text = text,
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        lineHeight = 15.sp,
        softWrap = false,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .height(280.dp)
            .background(MaterialTheme.colorScheme.surfaceVariant, PanelShape)
            .verticalScroll(rememberScrollState())
            .horizontalScroll(rememberScrollState())
            .padding(12.dp),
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
