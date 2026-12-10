# Reel Pilot on F-Droid

Reel Pilot isn't listed on F-Droid yet. This page covers what's ready, what to expect from
the review, and a draft of the build recipe F-Droid needs.

## What's ready in this repository

- **Free software only.** MIT license. AndroidX, Jetpack Compose and Kotlin are Apache 2.0.
  No Google Play Services, no trackers, no ads, and no network permission.
- **No Google blob in the APK.** AGP's encrypted "Dependency metadata" block is turned off
  (`dependenciesInfo` in `app/build.gradle.kts`), so the signing block holds only the signature.
- **The listing** lives in [`fastlane/metadata/android/en-US/`](../fastlane/metadata/android/en-US/):
  title, short and full description, icon, feature graphic and screenshots. For every stable
  release, `scripts/release.sh` adds `changelogs/<versionCode>.txt`, which F-Droid shows as
  "What's new".
- **Version detection.** `version.properties` holds `version=` and a literal `versionCode=`,
  which F-Droid's update checker can read without running Gradle.
- **Reproducible builds**, checked on 10 December 2026 on macOS with JDK 21:
  - Two clean release builds in different folders were identical byte for byte.
  - An APK signed by the build, with its signature removed, equalled the unsigned build.

  That's what F-Droid needs in order to ship the APK from GitHub, signed with your key, instead
  of signing its own build. It hasn't been tried on F-Droid's build server, which runs Debian
  with its own JDK 21, and that is where differences usually show up.

## What to expect

- **Anti-feature `NonFreeDep`.** The app only works with the proprietary Instagram app.
  F-Droid shows a notice on the listing, and the full description already explains why.
- **Age of the repository.** F-Droid's inclusion policy prefers apps developed in public for
  at least three months. This repository became public on 10 December 2026, so reviewers may
  ask you to wait.
- **Review changes.** Reviewers usually adjust the recipe, for example the JDK setup and the
  category.
- **New build tools.** The build uses Gradle 9.9 and AGP 9.5. If F-Droid's build server doesn't
  support that Gradle version yet, the build waits until it does.

## Signing: decide before the first listing

The draft recipe below asks F-Droid to **verify and ship your own signed APK**, using its
`Binaries` and `AllowedAPKSigningKeys` fields:

- **With those fields:** GitHub and F-Droid installs are the same app, so either can update the
  other. But F-Droid publishes a version only when its build matches your APK exactly. If one
  doesn't match, that version doesn't appear on F-Droid until the build is fixed.
- **Without them:** F-Droid signs its own build. That always works, but F-Droid and GitHub
  installs can't update each other; users have to uninstall to switch.

Switching between the two later forces every F-Droid user to reinstall.

## How to submit

Wait until the first stable release (1.6.0) is out, because the recipe points at a released
commit and its APK. Both routes need a GitLab account:

1. **Merge request (faster).** Add `metadata/com.r4reetik.reelpilot.yml` (the draft below) to
   [fdroiddata](https://gitlab.com/fdroid/fdroiddata) in a merge request. Its contributing
   guide explains how to test the recipe locally with `fdroid build` first.
2. **Request for packaging.** Open an issue in the [RFP tracker](https://gitlab.com/fdroid/rfp/-/issues)
   with a link to this repository, and a volunteer writes the recipe. This is slower.

## Draft recipe

Fill in the two placeholders:

- **The commit `v1.6.0` points to:** run `git rev-list -n 1 v1.6.0`.
- **The signing certificate SHA-256:** it's in the 1.6.0 release notes. Write it in lower case,
  without colons.

```yaml
Categories:
  - Multimedia # reviewers may pick another
License: MIT
AuthorName: r4reetik
SourceCode: https://github.com/r4reetik/reel-pilot
IssueTracker: https://github.com/r4reetik/reel-pilot/issues
Changelog: https://github.com/r4reetik/reel-pilot/blob/HEAD/CHANGELOG.md

AntiFeatures:
  - NonFreeDep

RepoType: git
Repo: https://github.com/r4reetik/reel-pilot.git
Binaries: https://github.com/r4reetik/reel-pilot/releases/download/v%v/reel-pilot-v%v.apk

Builds:
  - versionName: 1.6.0
    versionCode: 10600
    commit: <full commit hash of v1.6.0>
    subdir: app
    # The build needs JDK 21. If the build server's default JDK is older, reviewers add
    # the lines that install it here (sudo: ...).
    gradle:
      - yes

AllowedAPKSigningKeys: <signing certificate SHA-256, lower case, no colons>

AutoUpdateMode: Version
UpdateCheckMode: Tags ^v[0-9]+\.[0-9]+\.[0-9]+$
UpdateCheckData: version.properties|versionCode=(\d+)|.|version=([\d.]+)
CurrentVersion: 1.6.0
CurrentVersionCode: 10600
```

`UpdateCheckMode` follows stable tags only, so pre-releases such as `v1.6.0-rc.1` never reach
F-Droid. `UpdateCheckData` reads both numbers from `version.properties` at each tag.

## Keeping builds reproducible

- Keep anything that changes between builds out of the APK: timestamps, random IDs, absolute
  paths, the machine's name.
  - `META-INF/version-control-info.textproto` (the commit hash) is fine, because both builds
    use the same tagged commit.
  - The baseline profile (`assets/dexopt/baseline.prof`) came out identical in the check above.
- Don't commit binaries (jars, APKs, prebuilt libraries). F-Droid's scanner rejects them.
- After build changes, repeat the check:
  1. Build `./gradlew clean assembleRelease` in two copies of the repository, each in its own
     folder.
  2. Compare `app/build/outputs/apk/release/app-release-unsigned.apk` from both with `cmp`.
