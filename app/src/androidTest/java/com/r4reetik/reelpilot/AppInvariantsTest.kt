package com.r4reetik.reelpilot

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.PermissionInfo
import android.view.accessibility.AccessibilityManager
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.r4reetik.reelpilot.service.ReelPilotAccessibilityService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Promises the app makes (README → Privacy) and settings it can't work without, checked
 * against the app as actually installed — i.e. after manifest merging pulled in every
 * library's entries.
 */
@RunWith(AndroidJUnit4::class)
class AppInvariantsTest {

    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun hasNoInternetAccess() {
        val requested = requestedPermissions()
        assertFalse("INTERNET must never be requested: $requested", "android.permission.INTERNET" in requested)
        assertFalse("ACCESS_NETWORK_STATE: $requested", "android.permission.ACCESS_NETWORK_STATE" in requested)
    }

    @Test
    fun requestsNoDangerousOrSpecialPermissions() {
        val pm = context.packageManager
        for (name in requestedPermissions()) {
            val info = runCatching { pm.getPermissionInfo(name, 0) }.getOrNull() ?: continue
            val base = info.protection
            assertTrue(
                "$name has protection level $base; only normal or signature permissions are allowed",
                base == PermissionInfo.PROTECTION_NORMAL || base == PermissionInfo.PROTECTION_SIGNATURE,
            )
        }
        assertFalse("SYSTEM_ALERT_WINDOW", "android.permission.SYSTEM_ALERT_WINDOW" in requestedPermissions())
    }

    @Test
    fun accessibilityServiceIsScopedToInstagramWithTheFlagsDetectionNeeds() {
        val am = context.getSystemService(AccessibilityManager::class.java)
        val info = am.installedAccessibilityServiceList.firstOrNull {
            it.resolveInfo.serviceInfo.packageName == context.packageName &&
                it.resolveInfo.serviceInfo.name == ReelPilotAccessibilityService::class.java.name
        }
        assertNotNull("the service must be installed", info)
        info!!
        assertEquals(listOf("com.instagram.android"), info.packageNames?.toList())
        // Without these, view ids come back null and card internals are pruned: detection
        // fails silently (docs/INSTAGRAM_UI.md).
        assertTrue("flagReportViewIds", info.flags and AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS != 0)
        assertTrue(
            "flagIncludeNotImportantViews",
            info.flags and AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS != 0,
        )
        assertTrue(
            "canRetrieveWindowContent",
            info.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT != 0,
        )
    }

    @Test
    fun settingsAreExcludedFromBackup() {
        val app = context.packageManager.getApplicationInfo(context.packageName, 0)
        assertTrue("android:allowBackup must be false", app.flags and android.content.pm.ApplicationInfo.FLAG_ALLOW_BACKUP == 0)
    }

    /**
     * Release builds only keep the code of the initializers named in proguard-rules.pro, so one
     * a library adds later would crash them at start. Keep it there as well, or remove it in
     * the manifest as is done for EmojiCompat.
     */
    @Test
    fun onlyTheKnownLibraryInitializersRunAtStart() {
        val provider = ComponentName(context, "androidx.startup.InitializationProvider")
        val flags = PackageManager.ComponentInfoFlags.of(PackageManager.GET_META_DATA.toLong())
        val metaData = context.packageManager.getProviderInfo(provider, flags).metaData
        val initializers = metaData.keySet().filter { metaData.getString(it) == "androidx.startup" }
        assertEquals(listOf("androidx.profileinstaller.ProfileInstallerInitializer"), initializers)
    }

    private fun requestedPermissions(): List<String> =
        context.packageManager
            .getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
            .requestedPermissions?.toList().orEmpty()
}
