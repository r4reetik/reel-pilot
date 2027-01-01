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
- **Reproducible builds.** The release workflow builds every version twice, in different
  folders, and stops before publishing if the signed APK without its signature isn't identical
  to the unsigned build (`scripts/check-reproducible.py`). That's what F-Droid needs in
  order to ship the APK from GitHub, signed with your key, instead of signing its own build.
  It hasn't been tried on F-Droid's build server, which runs Debian with its own JDK 21, and
  that is where differences usually show up.

## What to expect

- **Anti-feature `NonFreeDep`.** The app only works with the proprietary Instagram app.
  F-Droid shows a notice on the listing, and the full description already explains why.
- **Age of the repository.** F-Droid's [inclusion policy](https://f-droid.org/docs/Inclusion_Policy/)
  asks for at least six months of active development in public. This repository became public
  on 10 December 2026, so expect to be asked to wait until about **10 June 2027**. Asking
  earlier does no harm, but may just be put on hold.
- **Trademarks.** The policy also asks that an app doesn't use others' trademarks without
  permission. Reel Pilot names Instagram only to say what it works with. It uses none of
  Instagram's artwork, and its colours and icon are its own.
- **Android's developer verification.** Since 30 September 2026, certified Android devices in
  Brazil, Indonesia, Singapore and Thailand by default only install apps whose package name and
  signing key are registered by a verified developer, and Google plans to extend this to other
  countries from 2027. It covers GitHub and F-Droid installs. Registering the release key
  once (in the Play Console or Android Developer Console) covers both, because F-Droid ships
  the APK signed with that key.
- **Review changes.** Reviewers usually adjust the recipe, for example the JDK setup and the
  category.
- **New build tools.** The build uses Gradle 9.9 and AGP 9.5, and runs on JDK 21, which F-Droid's
  build server has. If the server doesn't support that Gradle version yet, the build waits
  until it does.
- **Another possible label, `NonFreeNet`.** Some reviewers add it to apps that depend on a
  proprietary network service. Reel Pilot itself never connects to anything, so `NonFreeDep`
  is the accurate one.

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

Wait until the first stable release (2.0.0) is out, because the recipe points at a released
commit and its APK. You need a GitLab account.

1. **Request for packaging.** F-Droid asks first-time contributors to start here: open an issue
   in the [RFP tracker](https://gitlab.com/fdroid/rfp/-/issues) with a link to this repository,
   and say that you're the developer and have a recipe ready.
2. **Merge request.** Fork [fdroiddata](https://gitlab.com/fdroid/fdroiddata), add the draft
   below as `metadata/com.r4reetik.reelpilot.yml`, check it with the commands below, and open
   a merge request that mentions the RFP issue.

```sh
fdroid readmeta                                  # the recipe parses
fdroid rewritemeta com.r4reetik.reelpilot        # puts it in F-Droid's standard format
fdroid checkupdates com.r4reetik.reelpilot
fdroid lint com.r4reetik.reelpilot
fdroid build -v -l com.r4reetik.reelpilot        # builds it and compares it with the GitHub APK
```

## Draft recipe

Fill in the two placeholders:

- **The commit `v2.0.0` points to:** run `git rev-list -n 1 v2.0.0`.
- **The signing certificate SHA-256:** it's in the 2.0.0 release notes. Write it in lower case,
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
  - versionName: 2.0.0
    versionCode: 20000
    commit: <full commit hash of v2.0.0>
    subdir: app
    gradle:
      - yes # builds with JDK 21; the server may need to be told to use it instead of its default

AllowedAPKSigningKeys: <signing certificate SHA-256, lower case, no colons>

AutoUpdateMode: Version
UpdateCheckMode: Tags ^v[0-9]+\.[0-9]+\.[0-9]+$
UpdateCheckData: version.properties|versionCode=(\d+)|.|version=([\d.]+)
CurrentVersion: 2.0.0
CurrentVersionCode: 20000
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
- The release workflow checks every version. To check a build change yourself, run
  `./gradlew clean assembleRelease` in two clones of the same commit, one of them with signing
  set up, and compare: `scripts/check-reproducible.py SIGNED.apk UNSIGNED.apk`. It lists the
  files that differ.
- If a version fails the check only on `assets/dexopt/baseline.prof`, re-run the workflow:
  that file has been known to vary between builds in other projects.
