package com.r4reetik.reelpilot.ui.onboarding

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.widget.Toast

private const val TAG = "ReelPilot"

/** Deep-link to this app's details page, where "Allow restricted settings" lives. */
internal fun Context.openAppDetailsSettings() {
    startSettingsSafely(
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        ),
    )
}

/** Deep-link to the system Accessibility settings list. */
internal fun Context.openAccessibilitySettings() {
    startSettingsSafely(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
}

private fun Context.startSettingsSafely(intent: Intent) {
    try {
        startActivity(intent)
    } catch (e: Exception) {
        Log.w(TAG, "Could not open settings screen for action=${intent.action}", e)
        Toast.makeText(this, "Couldn't open that settings screen.", Toast.LENGTH_SHORT).show()
    }
}
