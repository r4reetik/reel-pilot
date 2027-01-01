import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    // Kotlin comes from AGP's built-in Kotlin support (android.builtInKotlin). Only the
    // Compose compiler plugin is applied explicitly; AGP then enables the Compose feature.
    alias(libs.plugins.kotlin.compose)
}

// ---- Version ----------------------------------------------------------------------------
// Single source of truth: version.properties at the repo root (`version=MAJOR.MINOR.PATCH`,
// optionally with a pre-release suffix such as `-rc.1`). scripts/release.sh bumps it; see
// docs/RELEASING.md. Updates need a strictly increasing versionCode, so it is derived:
//   versionCode = MAJOR * 10000 + MINOR * 100 + PATCH        (1.5.0 -> 10500)
// which is why MINOR and PATCH must stay below 100. A pre-release suffix doesn't change the
// code (1.6.0-rc.1 and 1.6.0 are both 10600). Builds before 1.5.0 used codes 1..6.
val versionFile = layout.settingsDirectory.file("version.properties")
val appVersionName: String = run {
    val text = providers.fileContents(versionFile).asText.orNull
        ?: throw GradleException("Missing ${versionFile.asFile}: it must contain a line like `version=1.5.0`.")
    Properties().apply { load(text.reader()) }.getProperty("version")?.trim()
        ?: throw GradleException("version.properties has no `version=` entry (expected e.g. `version=1.5.0`).")
}
val derivedVersionCode: Int = run {
    val semver = Regex("""(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)(-[0-9A-Za-z-]+(\.[0-9A-Za-z-]+)*)?""")
    val parts = semver.matchEntire(appVersionName)?.groupValues?.subList(1, 4)?.map { it.toLongOrNull() }
    if (parts == null || parts.any { it == null }) {
        throw GradleException(
            "version.properties: `version=$appVersionName` is not a semantic version. Expected " +
                "MAJOR.MINOR.PATCH without leading zeros, e.g. 1.5.0 (or 1.6.0-rc.1 for a pre-release).",
        )
    }
    val (major, minor, patch) = parts.map { it!! }
    if (minor >= 100 || patch >= 100) {
        throw GradleException(
            "version.properties: `version=$appVersionName`: MINOR and PATCH must be below 100, because " +
                "versionCode = MAJOR * 10000 + MINOR * 100 + PATCH. Bump the next component instead.",
        )
    }
    val code = major * 10_000 + minor * 100 + patch
    // The largest versionCode Android tools and app stores accept.
    if (code > 2_100_000_000L) throw GradleException("versionCode $code for $appVersionName is too large.")
    code.toInt()
}

// version.properties also states the versionCode as a literal (`versionCode=10500`), for tools
// that read it without running Gradle, such as F-Droid's update checker. It must match.
val appVersionCode: Int = run {
    val text = providers.fileContents(versionFile).asText.get()
    val stated = Properties().apply { load(text.reader()) }.getProperty("versionCode")?.trim()
        ?: throw GradleException(
            "version.properties has no `versionCode=` entry. Add `versionCode=$derivedVersionCode` " +
                "(MAJOR * 10000 + MINOR * 100 + PATCH for $appVersionName); scripts/release.sh keeps it in step.",
        )
    if (stated != derivedVersionCode.toString()) {
        throw GradleException(
            "version.properties: `versionCode=$stated` doesn't match `version=$appVersionName`, which gives " +
                "$derivedVersionCode. Fix the file, or let scripts/release.sh write both lines.",
        )
    }
    derivedVersionCode
}

tasks.register("printVersion") {
    group = "help"
    description = "Prints versionName and versionCode as derived from version.properties."
    // Plain values only, so the action is configuration-cache safe.
    val printedName = appVersionName
    val printedCode = appVersionCode
    doLast {
        println("versionName=$printedName")
        println("versionCode=$printedCode")
    }
}

// ---- Release signing ---------------------------------------------------------------------
// Each value is looked up in this order, first hit wins:
//   1. environment (CI): REEL_PILOT_KEYSTORE_FILE, REEL_PILOT_KEYSTORE_PASSWORD,
//      REEL_PILOT_KEY_ALIAS, REEL_PILOT_KEY_PASSWORD (see .github/workflows/release.yml);
//   2. keystore.properties at the repo root: git-ignored, never committed (see
//      keystore.properties.example).
// With no keystore file from either source, release builds are produced unsigned. That is fine
// for local checks and CI, but releases must be signed with the release key.
val keystoreProps = Properties().apply {
    providers.fileContents(layout.settingsDirectory.file("keystore.properties")).asText.orNull
        ?.let { load(it.reader()) }
}

fun signingValue(envName: String, propName: String): String? =
    providers.environmentVariable(envName).orNull?.takeIf { it.isNotBlank() }
        ?: keystoreProps.getProperty(propName)?.trim()?.takeIf { it.isNotEmpty() }

val releaseStorePath = signingValue("REEL_PILOT_KEYSTORE_FILE", "storeFile")
val releaseStorePassword = signingValue("REEL_PILOT_KEYSTORE_PASSWORD", "storePassword")
val releaseKeyAlias = signingValue("REEL_PILOT_KEY_ALIAS", "keyAlias")
val releaseKeyPassword = signingValue("REEL_PILOT_KEY_PASSWORD", "keyPassword")
if (releaseStorePath != null) {
    val missing = listOfNotNull(
        "keystore password (REEL_PILOT_KEYSTORE_PASSWORD / storePassword)".takeIf { releaseStorePassword == null },
        "key alias (REEL_PILOT_KEY_ALIAS / keyAlias)".takeIf { releaseKeyAlias == null },
        "key password (REEL_PILOT_KEY_PASSWORD / keyPassword)".takeIf { releaseKeyPassword == null },
    )
    // Not fatal here, so debug builds keep working; signing the release fails later with AGP's error.
    if (missing.isNotEmpty()) logger.warn("Release signing is incomplete, missing: ${missing.joinToString()}.")
}

android {
    namespace = "com.r4reetik.reelpilot"
    // Latest stable platform (37.2). The Compose libraries need at least 37.1 (Compose 1.13
    // checks it in its AAR metadata). targetSdk stays at 36: that is a separate choice about
    // runtime behavior, not about which APIs we compile against.
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.r4reetik.reelpilot"
        minSdk = 33
        targetSdk = 36
        // From version.properties (see the top of this file). Android only installs an update
        // with a higher versionCode.
        versionCode = appVersionCode
        versionName = appVersionName

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (releaseStorePath != null) {
            create("release") {
                // Relative paths are resolved against the repo root.
                storeFile = File(releaseStorePath).takeIf { it.isAbsolute }
                    ?: layout.settingsDirectory.file(releaseStorePath).asFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        debug {
            // Fast iteration: no shrinking/obfuscation in debug.
        }
        release {
            // R8 (full mode is enabled in gradle.properties) + resource shrinking.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            // Its rule keeps every startup initializer, used or not, and with EmojiCompat's a lot
            // of code that never runs. proguard-rules.pro keeps the one the manifest starts.
            optimization { keepRules { ignoreFrom("androidx.startup:startup-runtime") } }
            if (releaseStorePath != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    // AGP otherwise adds a "Dependency metadata" block, encrypted for Google Play, to the APK's
    // signing block. It's only useful to Play, and F-Droid's checks flag it as an opaque blob.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true // exposes BuildConfig.DEBUG for the dev-only scan trigger
    }

    // The app is in English only. Without this, AndroidX's own strings come along in 80-odd
    // languages, and TalkBack would mix them into English sentences.
    androidResources {
        localeFilters += "en"
    }
}

// Release builds leave out files from libraries that nothing reads at run time. Debug builds keep
// them, because Android Studio's Layout Inspector needs the .version files.
androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        variant.packaging.resources.excludes.addAll(
            "META-INF/*.version", // for Layout Inspector
            "**/*.kotlin_builtins", // for kotlin-reflect, which isn't used
            "DebugProbesKt.bin", // for the coroutines debugger
            // Every AndroidX library is under the same Apache 2.0 license, and most bring a copy.
            // One has to stay: it's in META-INF/androidx/collection/collection.
            "META-INF/androidx/{annotation,lifecycle}/**/LICENSE.txt",
            "META-INF/androidx/collection/collection-ktx/LICENSE.txt",
        )
        // Lets Compose walk a path on Android 13. R8 removes the only code that calls it, and
        // `-checkdiscard` in proguard-rules.pro fails the build if that ever changes.
        variant.packaging.jniLibs.excludes.add("**/libandroidx.graphics.path.so")
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.JVM_17
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)

    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
}
