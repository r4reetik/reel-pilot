# Reel Pilot

[![CI](https://github.com/r4reetik/reel-pilot/actions/workflows/ci.yml/badge.svg)](https://github.com/r4reetik/reel-pilot/actions/workflows/ci.yml)
[![License: MIT](https://img.shields.io/badge/license-MIT-blue.svg)](LICENSE)

Reel Pilot is a small Android companion app for watching the reels and posts people share
with you in Instagram direct messages, one after another, without scrolling the chat and
tapping each one.

Open a shared reel from a chat, using Reel Pilot's play button or by tapping it yourself.
Then step to the **next** (newer) or **previous** (older) shared reel. Reel Pilot goes back
to the chat, finds that reel and opens it in Instagram's normal full-screen viewer. It
includes only what was shared **with you**. It skips what you sent, quoted previews in
replies, and reactions to your story. If a tap opens something that isn't a reel or post,
such as a story or a profile, Reel Pilot backs out and moves on.

It has **no internet permission** and requests **no permissions** at all (see
[Privacy](#privacy)).

> **Not affiliated with Instagram or Meta.** Reel Pilot works by reading Instagram's screen
> through Android's accessibility service and tapping on your behalf. Instagram's terms
> restrict automated access to their service, so use it at your own discretion. Reel Pilot
> only does what you could do by hand, one tap at a time and only when you press a control.
> It never likes, comments, follows, sends messages or changes settings.

---

## Install

- **GitHub Releases:** download `reel-pilot-vX.Y.Z.apk` from the
  [latest release](https://github.com/r4reetik/reel-pilot/releases/latest). Each release
  lists SHA-256 checksums. Android requires one extra step for sideloaded accessibility
  apps (step 2 below).
- **Build it yourself:** see [Development](#development).

Requirements: Android 13 or newer and the Instagram app.

### Setup

Open the app and follow the one-time onboarding. Each card ticks itself off when done.

1. **How Reel Pilot works.** Read what it accesses and why, then tap **Agree**. Until you
   agree, Reel Pilot does nothing at all.
2. **Allow restricted settings** (sideloaded installs only). Android greys out a sideloaded
   app's accessibility toggle until you open **App info → ⋮ → Allow restricted settings**.
3. **Turn on Reel Pilot** in **Accessibility settings**.

> Android 17+: if **Advanced Protection** is on, Android lets only dedicated assistive apps
> use accessibility, so Reel Pilot can't be enabled.

---

## Using it

Choose either control style, or both, in **Settings → Controls**.

| | On-screen controls (default) | Volume keys |
|---|---|---|
| Start | A floating **play button** in a chat opens the bottom-most fully visible shared reel | Tap any shared reel yourself |
| Next / previous | **← →** on a floating bar (draggable, snaps to an edge) | **Volume Down** = next, **Volume Up** = previous |
| Close | **✕** on the bar, or Instagram's back | Instagram's back |
| Volume | Normal | **Hold** a volume key to change the volume as usual |
| Feedback | The bar shows the reel's reaction; ← / → turns grey and hits a stop at the oldest / newest reel; a haptic tick per step | A haptic tick per step, a "reject" buzz at the newest / oldest reel |

- **Steps follow what you're watching**, even if you opened the reel by hand. They stop
  cleanly at the newest and oldest shared reel.
- **Press twice to skip.** Presses made while a step is running aren't lost: → → goes
  straight to the second reel, and → ← cancels out.
- **Long chats.** Going back, Reel Pilot waits for Instagram to load older messages, and
  pages through history with instant jumps instead of animated scrolls.

### Settings

- **Controls:** on-screen controls and/or volume keys.
- **Detect posts:** also step through shared posts (reels are always included).
- **Unreacted only:** in one-to-one chats, skip what you've already reacted to. Group chats
  always include everything, since a reaction there could be anyone's. Finding the next
  unreacted reel can take a while; **✕** (or play again) stops the search.
- **Opacity** of the floating play button and control bar.
- **Privacy:** the disclosure, the privacy policy, and **withdraw consent**, which stops
  Reel Pilot immediately.

---

## Privacy

- **No network.** Reel Pilot has no `INTERNET` permission, so it cannot send anything
  anywhere. There is no analytics, telemetry, crash reporting, ads or networking library
  in the project.
- **No permissions.** The only permission in the manifest is `BIND_ACCESSIBILITY_SERVICE`,
  declared *on the service*. The system holds it to bind the service; the app never asks
  for it. AndroidX adds two standard, app-internal entries; neither touches the network or
  needs your approval.
- **Nothing recorded.** What it reads from Instagram's screen is used in the moment and
  then discarded.
- **Your settings stay on the device.** They are the only thing saved (control style,
  options, opacity, button position, consent). They are excluded from backup and device
  transfer.
- **Keys.** In the optional volume-key mode it reacts only to Volume Up/Down while a reel
  opened from a chat is on screen. It never sees what you type.

Full policy: [`docs/privacy-policy.html`](docs/privacy-policy.html).

---

## How it works

Everything runs in one process: an accessibility service scoped to `com.instagram.android`.

- **Reading.** While Instagram is open, the service reads the on-screen accessibility tree.
  It looks things up by view id (one call into Instagram per lookup, instead of walking the
  tree) to recognise a DM chat, find the shared reels and posts in it, read their
  reactions, and see which reel is open in the viewer.
- **Acting.** Only when you press a control does it inject taps (`dispatchGesture`) and
  scroll the chat's message list with accessibility actions: page scrolls, an instant jump
  to a list row, and show-on-screen. Every wait is paced by the screen, not by fixed
  delays.
- **Drawing.** The controls are `TYPE_ACCESSIBILITY_OVERLAY` windows drawn by the service
  itself, so it needs no "draw over other apps" permission. You get the play button in a
  chat, the control bar in the viewer, and nothing elsewhere.

```text
app/src/main/java/com/r4reetik/reelpilot/
├─ core/        Bounds, UiNode (the view-tree seam), Logger            pure Kotlin
├─ instagram/   IgIds (every Instagram view id), Matcher (reads the     pure Kotlin
│               screen), models, diagnostics
├─ nav/         Navigator (play / next / previous) behind small ports  pure Kotlin
├─ service/     the AccessibilityService; ScreenWatcher (when to show the controls) and
│               VolumeKeys are pure Kotlin too; A11yNode and the other Android ports
├─ overlay/     floating play button and control bar (Views in overlay windows)
├─ ui/          onboarding, settings, privacy, diagnostics (Jetpack Compose); how it
│               should look and why: docs/DESIGN.md
└─ data/        settings and app state
app/src/debug/  developer tools driven over adb; release builds have an empty stand-in
```

`core/`, `instagram/` and `nav/` have no Android dependencies. The accessibility API sits
behind `UiNode`, and timing behind `Scheduler`, so the whole navigation logic runs in plain
JVM tests (see [Testing](#testing)).

Why not something simpler? Instagram's DM viewer holds a single reel: swiping just
continues the same reel. The chat's "shared content" list can't tell who sent each item
and has no reactions. Driving the chat itself is the only approach that works.

---

## Development

You need Android Studio (for the SDK and JDK 21), and a device or emulator with Android 13+
and Instagram. Use a **test account** if you can: Reel Pilot drives real chats, and opening
an unread chat marks it as seen.

```sh
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"   # macOS

./gradlew testDebugUnitTest      # JVM unit tests (fast, no device)
./gradlew lintRelease            # Android lint; errors fail the build
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug           # onto the connected device
./gradlew -q printVersion        # version from version.properties
```

[CONTRIBUTING.md](CONTRIBUTING.md) covers setup details, enabling the service from adb,
commit style and pull requests.

### Testing

- **Real Instagram screens.** [`MatcherFixtureTest`](app/src/test/java/com/r4reetik/reelpilot/instagram/MatcherFixtureTest.kt)
  runs the screen-reading logic against sanitized captures of real Instagram screens in
  [`app/src/test/resources/fixtures/`](app/src/test/resources/fixtures/). These cover the
  current version and an older one: chats, groups, story replies, the viewer, the feed.
- **A simulated Instagram.** [`NavigatorTest`](app/src/test/java/com/r4reetik/reelpilot/nav/NavigatorTest.kt)
  drives the real Navigator against [`FakeInstagram`](app/src/test/java/com/r4reetik/reelpilot/testing/FakeInstagram.kt),
  a chat that scrolls, animates, loads history, swallows taps and opens stories, on a
  virtual clock. Whole sessions of play / next / previous run in milliseconds,
  deterministically. Each test's step-by-step trace is written to `app/build/nav-traces/`.
- Plus unit tests for the volume keys, when the controls show and hide, the geometry, anchor
  and tap-placement math and the diagnostics dump.
- **On the device** (`./gradlew connectedDebugAndroidTest`): the installed app has no
  internet access, no dangerous permissions and the accessibility flags detection needs, and
  starts no library code it doesn't know about; the `AccessibilityNodeInfo` adapter maps
  correctly; the control bar's arrows show and say when there's nothing further.

CI runs `testDebugUnitTest lintRelease assembleDebug assembleRelease` on every push and pull
request, and the on-device tests on an emulator for every push to `main`.

### When Instagram changes its layout

Instagram renames view ids from time to time, and detection breaks. All ids live in
[`IgIds.kt`](app/src/main/java/com/r4reetik/reelpilot/instagram/IgIds.kt), and a hidden
**Diagnostics** screen shows what detection sees (**Settings → long-press the version
label**). [docs/INSTAGRAM_UI.md](docs/INSTAGRAM_UI.md) explains what Reel Pilot relies on,
how to capture a screen safely, and how to turn it into a regression test.

### Releasing

```sh
scripts/release.sh patch     # 1.6.0 → 1.6.1   (fixes, Instagram layout fixes)
scripts/release.sh minor     # 1.6.1 → 1.7.0   (features)
scripts/release.sh major     # 1.7.0 → 2.0.0
scripts/release.sh minor --dry-run
```

The script runs the checks, bumps `version.properties` (the Android `versionCode` is
derived from it), turns the changelog's **Unreleased** notes into the release notes,
commits, tags and pushes. The tag triggers a GitHub Actions workflow that builds and signs
the APK and publishes a GitHub Release. Full guide: [docs/RELEASING.md](docs/RELEASING.md).
F-Droid: the listing (texts, icon, screenshots) is in
[`fastlane/metadata/android/en-US/`](fastlane/metadata/android/en-US/), and getting listed is
described in [docs/F-DROID.md](docs/F-DROID.md).

---

## Contributing

Bug reports, Instagram layout reports and pull requests are welcome. Read
[CONTRIBUTING.md](CONTRIBUTING.md) first. Two rules matter most: nothing from a real account
(names, messages, raw screen dumps) may enter the repository, and changes may not add
network access or permissions. Report security issues privately, as described in
[SECURITY.md](SECURITY.md).

## License

[MIT](LICENSE) © r4reetik
