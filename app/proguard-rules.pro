# Reel Pilot — release R8 rules.
# R8 full mode is enabled via android.enableR8.fullMode=true in gradle.properties.
# Minify + resource shrinking are on for the release build (app/build.gradle.kts).

# The accessibility service is instantiated by the Android framework from the
# manifest, so keep its name and constructor (AGP's manifest rules do too; this makes it
# explicit). Its framework callbacks are overrides, which R8 keeps by itself; everything
# else in it may be shrunk and renamed like the rest of the app.
-keep class com.r4reetik.reelpilot.service.ReelPilotAccessibilityService { <init>(); }

# Everything else (overlay Views, Compose UI, data, nav) is referenced directly in
# Kotlin — no reflection or XML-inflated views — so no further keep rules are needed;
# R8 is free to shrink/obfuscate it all.

# Strip routine logging from release so Logcat is quiet. R8 removes these calls
# because their return value is unused (assumenosideeffects). Warnings/errors are
# kept (Log.w / Log.e) for genuine problems; our verbose nav/thread chatter is all
# Log.d and disappears entirely.
-assumenosideeffects class android.util.Log {
    public static int v(...);
    public static int d(...);
    public static int i(...);
}
