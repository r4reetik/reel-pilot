package com.r4reetik.reelpilot.service

import android.accessibilityservice.AccessibilityService
import com.r4reetik.reelpilot.core.UiNode
import com.r4reetik.reelpilot.data.DmContext
import com.r4reetik.reelpilot.nav.Navigator
import com.r4reetik.reelpilot.overlay.OverlayController

/** Debug builds have developer tools here (src/debug); release builds have none. */
@Suppress("UNUSED_PARAMETER")
internal class DevTools(
    service: AccessibilityService,
    overlay: OverlayController,
    navigator: Navigator,
    diagnostics: DiagnosticsCapture,
) {
    fun start() = Unit
    fun stop() = Unit
    fun onLook(root: UiNode?, context: DmContext) = Unit
}
