# Contributing to Reel Pilot

Thanks for helping! Bug reports, Instagram layout reports, fixes and ideas are all welcome.
Please follow the [code of conduct](CODE_OF_CONDUCT.md). Report security problems privately as
described in [SECURITY.md](SECURITY.md), not in public issues.

Two rules shape everything in this project:

- **Privacy.** Reel Pilot reads other people's chats on the user's screen. Nothing from a real
  account (names, usernames, profile photos, message text, raw screen dumps) may end up in
  code, tests, fixtures, screenshots, issues or pull requests. Sanitize first, always.
- **No network, no extra permissions.** The app has no `INTERNET` permission and requests no
  runtime permissions; its only capability is the accessibility service. Changes that add
  either won't be merged without a prior discussion in an issue.

## Development setup

You need:

- **Android Studio** (current stable), which also provides the JDK and the Android SDK.
- **JDK 21.** The Gradle daemon is pinned to JDK 21 (`gradle/gradle-daemon-jvm.properties`) and
  is provisioned automatically if it's missing. The `./gradlew` launcher itself also needs a
  JDK that Gradle 9.9 supports; a very new system JDK may not work. Point `JAVA_HOME` at
  Android Studio's bundled runtime:

  ```sh
  # macOS
  export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
  # Linux (adjust to where Android Studio is installed)
  export JAVA_HOME="$HOME/android-studio/jbr"
  ```

- **Android SDK Platform 37.2** (`compileSdk` 37.2; `targetSdk` is 36, `minSdk` 33). Android
  Studio writes the SDK location to `local.properties`; on the command line `ANDROID_HOME`
  works too. AGP downloads missing SDK packages if their licenses are accepted.
- **A device or emulator with Android 13 or newer** and Instagram installed and signed in.
  A test account is best: Reel Pilot drives real chats, and opening an unread chat marks it as
  seen.

The build uses AGP 9's **built-in Kotlin**. Don't apply `org.jetbrains.kotlin.android`; only the
Compose compiler plugin is applied explicitly. Its version (`kotlin` in
`gradle/libs.versions.toml`) also sets the Kotlin version the app compiles with, so bump it as
one, as Dependabot does.

## Build, run, test

```sh
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug         # install on the connected device or emulator
./gradlew testDebugUnitTest    # JVM unit tests (traces in app/build/nav-traces/)
./gradlew lintRelease          # Android lint; errors fail the build
./gradlew testDebugUnitTest lintRelease assembleDebug assembleRelease   # exactly what CI runs
./gradlew connectedDebugAndroidTest   # on-device tests (CI runs them on main); uninstalls the app afterwards
./gradlew -q printVersion      # versionName / versionCode from version.properties
```

With several devices connected, choose one: `ANDROID_SERIAL=emulator-5554 ./gradlew installDebug`
(and `adb -s emulator-5554 …`).

To try it, open the app and accept the disclosure (Reel Pilot does nothing before that), then
enable its accessibility service in Android Settings, or from adb on a test device:

```sh
# Note: this replaces the list of enabled accessibility services.
adb shell settings put secure enabled_accessibility_services \
  com.r4reetik.reelpilot/com.r4reetik.reelpilot.service.ReelPilotAccessibilityService
adb shell settings put secure accessibility_enabled 1
adb logcat -s ReelPilot        # debug builds log here; release builds strip debug logging
```

`adb shell am force-stop com.r4reetik.reelpilot` also disables the accessibility service, so
enable it again afterwards. The same goes for running the on-device tests, which stop the
app; to keep your installed copy, run them with `./gradlew installDebug installDebugAndroidTest`
and `adb shell am instrument -w com.r4reetik.reelpilot.test/androidx.test.runner.AndroidJUnitRunner`.

Release builds (`./gradlew assembleRelease`) are minified with R8 and come out unsigned
unless a release key is configured; see [docs/RELEASING.md](docs/RELEASING.md).

## Branches, commits and pull requests

1. Fork the repository (or, as a collaborator, create a branch) from `main`. Name branches
   after the change, e.g. `fix/story-reply-skip` or `feat/unreacted-groups`.
2. Keep each pull request focused on one change. Open an issue first for anything large.
3. Write commit messages and the pull request title as
   [Conventional Commits](https://www.conventionalcommits.org/en/v1.0.0/):

   ```text
   type(optional scope): short summary in the imperative

   feat(nav): queue presses made while a step is running
   fix(matcher): skip "reacted to your story" cards
   docs: explain the diagnostics screen
   ```

   Types: `feat`, `fix`, `perf`, `refactor`, `test`, `docs`, `build`, `ci`, `chore`. Mark
   breaking changes with `!` (`feat!: …`) or a `BREAKING CHANGE:` footer.
4. Add an entry for every user-visible change under **Unreleased** in
   [CHANGELOG.md](CHANGELOG.md), in the matching subsection (Added, Changed, Deprecated,
   Removed, Fixed, Security). Write it for users, not for reviewers. Don't change
   `version.properties`; releases do that.
5. Make sure `./gradlew testDebugUnitTest lintRelease assembleDebug assembleRelease` passes. CI runs the same on
   every pull request and must be green before merging.
6. Pull requests are squash-merged, so the pull request title becomes the commit on `main`.

Code style follows [.editorconfig](.editorconfig) and the official Kotlin style (4 spaces,
lines up to 140 characters).

## When Instagram changes its layout

Reel Pilot recognizes chats, shared reels, the full-screen viewer and reactions by the view
ids in Instagram's accessibility tree. When Instagram renames or restructures them, detection
breaks, often only for some users at first, because Instagram rolls changes out gradually.

The details live in **[docs/INSTAGRAM_UI.md](docs/INSTAGRAM_UI.md)**: which ids Reel Pilot
relies on, how to capture a screen, and how to turn it into a test fixture. In short:

1. **Write down the exact Instagram version** (Android Settings → Apps → Instagram). Two
   phones on the same version can still differ during a rollout.
2. **See what detection sees.** In Reel Pilot, long-press the version label at the bottom of
   Settings to open **Diagnostics**, tap **Capture Instagram screen**, switch to the screen that
   misbehaves, and come back to read the tree dump and the **Matcher report**.
3. **Capture and sanitize.** With a debug build, save the screen with the `DEV_DUMP`
   broadcast (it doesn't disturb Instagram, unlike `adb shell uiautomator dump`, which
   closes the viewer and briefly reconnects accessibility services), then run it through
   **[scripts/sanitize-dump.py](scripts/sanitize-dump.py)**. The exact commands are in
   [docs/INSTAGRAM_UI.md](docs/INSTAGRAM_UI.md#capturing-a-screen). Check the output yourself
   before sharing it. Raw dumps (`*.raw.xml`, `recon/`) are git-ignored and must never be
   committed; only sanitized fixtures belong in the repository.
4. **Fix and pin it with a test.** Update the detection, add the sanitized dump as a fixture
   with a test that fails without the fix, and keep the old ids working while older Instagram
   versions are still around.
5. **Changelog:** add a **Fixed** entry that names the Instagram version.

If you can't fix it yourself, the "Instagram changed its layout" issue template asks for
exactly this information.

## Releases

Maintainers cut releases with `scripts/release.sh patch|minor|major`; GitHub Actions then
builds, signs and publishes them. The whole cycle is described in
[docs/RELEASING.md](docs/RELEASING.md).

## License

By contributing, you agree that your contributions are licensed under the
[MIT License](LICENSE) that covers this project.
