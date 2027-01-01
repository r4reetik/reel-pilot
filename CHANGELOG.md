# Changelog

All notable changes to Reel Pilot are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and this
project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html). Add your
entries under **Unreleased**; `scripts/release.sh` turns them into a version section when a
release is cut (see [docs/RELEASING.md](docs/RELEASING.md)).

Versions 1.0.0 to 1.5.0 were shipped with two-part version names (1.0 … 1.5) before this
repository was public; they are listed here as x.y.0 and have no tags or compare links.

## [Unreleased]

### Added

### Changed

### Deprecated

### Removed

### Fixed

### Security

## [2.0.0] - 2027-01-01

### Added

- Support for Instagram's new chat screen, which Instagram is testing on some accounts
  (seen with Instagram 458). It's drawn with Compose and has no view ids or message numbers,
  so the floating button never appeared in it. Reel Pilot now reads it by its layout: it
  finds shared reels and posts, skips yours and quoted replies, reads reactions, and tells
  group chats by the avatars on reactions and "seen by" rows. Stepping keeps its place by
  measuring how far each of its own scrolls moved the list, and waits for the list to stop
  easing before it taps.
- Diagnostics → **For a bug report**: copies the captured Instagram screen's layout with all
  text removed, safe to attach to an issue.
- Tests: the screen-reading logic runs against sanitized captures of real Instagram screens,
  and the navigation engine runs whole play / next / previous sessions against a simulated
  Instagram chat, on every build. On-device tests check that the installed app has no
  internet access, no dangerous permissions and the accessibility settings it relies on.
- [docs/INSTAGRAM_UI.md](docs/INSTAGRAM_UI.md) and `scripts/sanitize-dump.py`: how Reel Pilot
  reads Instagram, and how to capture a changed layout without leaking anyone's chats.
- Continuous integration on GitHub Actions: unit tests, Android lint and a debug APK for
  every push to `main` and every pull request.
- Release automation: `scripts/release.sh` bumps the version, rotates this changelog, commits
  and tags; a pushed tag builds, signs and checksums the APK and publishes it as a GitHub
  Release.
- Ready for F-Droid: a store listing in `fastlane/`, a "What's new" text per release, and a
  release build that comes out identical on every build, so F-Droid can verify and ship the
  signed APK from GitHub. Every release is checked for that before it's published. Release APKs
  no longer carry Google's encrypted "Dependency metadata" block.
- Ready for Google Play: the release workflow also builds the signed bundle Play needs, and
  [docs/PLAY_STORE.md](docs/PLAY_STORE.md) has the steps and the answers for its forms.
- MIT license, contribution guide, code of conduct, security policy, and issue and pull
  request templates.

### Changed

- New design, based on airport taxiway signs: black and yellow for where you are, yellow and black
  for what to press, red only when something stops the app from working. It covers the icon, the
  floating button and bar, every screen and the store graphics. The old purple, pink and orange
  looked too much like Instagram's own, and Reel Pilot isn't connected to Instagram or Meta.
- Every colour pair meets WCAG 2.2 AA contrast in light and dark theme, which a test now checks.
  The play button has a black edge, so it shows on any background. At the newest or oldest reel
  the arrow runs into a bar as well as turning grey, and TalkBack says so. Keyboard and switch
  users get a clear focus ring. See [docs/DESIGN.md](docs/DESIGN.md).
- Steps are quicker. Reel Pilot looks at the chat as soon as it's back after closing a reel
  (it's usable ~60–80 ms after Back; Reel Pilot used to wait 120 ms), and its taps no longer
  hold for 60 ms, since Instagram opens a share on release. In Instagram's new chat screen it
  taps as soon as a scroll has surely stopped instead of waiting out a fixed stillness: the
  screen's scroll eases on invisibly for ~100 ms and swallows taps until it ends. Measured
  on the emulator, a step to a share already on screen opens it in about 0.6 s instead of
  0.7 s, and one that has to scroll in about 1.06 s instead of 1.23 s. If a tap right after
  a scroll ever misses, Reel Pilot waits a little longer after scrolls from then on.
- Going back through a long chat is about four times faster: Reel Pilot now pages through
  older messages with instant jumps instead of animated scrolls (about 0.13 s a page instead
  of 0.5 s). If a jump ever lands somewhere unexpected, it goes back to scrolling.
- Next at the newest shared reel no longer scrolls the chat at all. The scroll used to nudge
  Instagram's vanish-mode hint into view, and a tap during that nudge could miss.
- All Instagram view ids now live in one place, each with fallbacks for older Instagram
  versions, and debug logging is compiled out of release builds entirely.
- The developer commands for adb are no longer part of release builds at all.
- Updated the build to Gradle 9.9, Kotlin 2.5, Compose 1.13 (Material 3 1.5) and the latest
  AndroidX releases. It now compiles against Android SDK platform 37.2.
- The control bar's buttons are bigger touch targets (48 dp) and the bar is no wider than before.
  In right-to-left languages its arrows no longer point the wrong way.
- The **Transparency** settings are now **Opacity** settings, with a 25% minimum: at 0% the
  controls were invisible but still caught taps.
- The floating button stays on screen after rotating, folding or resizing: it keeps its edge
  and relative height. Positions saved by earlier versions carry over.
- Lighter while a step runs: the spinner draws at 30 fps and the controls' opacity is applied
  by the system compositor instead of an extra drawing pass.
- TalkBack: the controls are announced as buttons, the play button says "Cancel search" while
  searching, settings switches and sliders have labels, and onboarding steps say whether
  they're done. Warning text and links have better contrast.
- The opacity settings preview each control over white and black at once.
- The app is 18% smaller than 1.5.0, at 1.5 MB. Release builds leave out native libraries
  nothing calls, AndroidX's translations (the app is in English only), an emoji font loader
  that Android 13 and up doesn't need, and duplicate license files. If a library update ever
  needs the native code or starts something new with the app, the build or a test fails.
- The app's own code is compiled when the app is installed or soon after, not interpreted
  first.
- The version now lives in `version.properties` as a semantic version, and the Android
  `versionCode` is derived from it (`major × 10000 + minor × 100 + patch`, so 1.5.0 is
  10500). It only ever grows, so updates still install over every earlier build. The file
  also states the `versionCode` itself, for tools like F-Droid's update checker.
- Release builds can be signed from environment variables (for CI) as well as from
  `keystore.properties`.

### Fixed

- Holding a volume key in volume-key mode changes the volume again. Android doesn't tell
  Reel Pilot that a key is being held, so a hold counted as a press and stepped to another reel.
- Instagram 460: checked, and group chats are recognised by the two pictures in the chat's
  header. Before, a group could pass for a one-to-one chat while no reactions were on screen,
  and **Unreacted only** then skipped reels in it.
- If you switch to another app while a step is running, the step stops. It used to press Back
  a few seconds later, in whatever app was in front by then.
- The floating controls adapt when you change Android's display size, instead of keeping their
  old size until the service restarts.
- Reel Pilot never taps outside the chat's visible message area. A card scrolled almost out
  of view used to be tapped at its full bounds, which could land on the header's call
  buttons or in the message box.
- If shares keep opening something other than the viewer (such as a story), a step gives up
  after three tries instead of trying every share in the chat.
- In chats that don't number their messages (Instagram before 458), two reels by the same
  creator are now told apart by where they are, instead of being mixed up.
- Instagram 458: the chat header is now drawn with Compose and lost its view ids. Reel Pilot
  reads the chat's name from the new header, so group chats are remembered again and
  **Unreacted only** stays out of them.
- Instagram 458: shared posts now open in the same viewer as reels. Reel Pilot reads who
  posted them, so Next and Previous step from a post you opened by hand.
- A chat is recognised even when one part of it is missing or renamed, for example a chat
  you can't reply to has no message box.
- Back from the setup screen opened through **Finish setup** returns to Settings instead of
  closing the app.
- Grabbing the floating button right after letting it go no longer makes it jitter between
  your finger and the screen edge.
- If Android refuses to show the floating controls once, Reel Pilot tries again instead of
  leaving them gone until the service restarts.

## [1.5.0] - 2026-10-15

### Added

- Google Play listing assets: icon, feature graphic and screenshots.

### Changed

- Adaptive accessibility polling: Reel Pilot reads the screen about twice a second instead
  of about seven times, and only speeds up around screen changes, so it costs less battery
  while you watch.
- Play with no shared item on screen walks back to the most recent older one instead of
  doing nothing.
- Settings are excluded from cloud backup and device-to-device transfer.

## [1.4.0] - 2026-10-09

### Added

- **Unreacted only** option: step only through the reels and posts you haven't reacted to
  yet. It applies in one-to-one chats only.
- Group chats are detected, so **Unreacted only** stays out of them.
- ✕ on the pill, or play pressed again, cancels a long search.

### Changed

- The reel opens first and its reaction is read off the main thread; the pill shows a
  spinner until the reaction is known.
- Returning to a row that has scrolled off screen is an instant jump instead of paging back
  through the chat.

## [1.3.0] - 2026-10-09

### Fixed

- "Reacted to your story" cards are skipped; they look like shared reels but aren't.
- When a tap opens a story, or anything else that isn't a reel or post, Reel Pilot goes back
  to the chat and skips that item instead of leaving you there.

## [1.2.0] - 2026-10-09

### Added

- Press queue: presses made while a step is running are kept, so › › skips straight to the
  second reel and › ‹ cancels.

### Changed

- Rewritten navigation engine:
  - single-call lookups by view id instead of walking Instagram's view tree, so a step now
    takes about 1.0–1.3 s (it was 1.5–1.9 s);
  - message-list rows are used as each item's identity, so two reels by the same creator no
    longer confuse it;
  - minimal show-on-screen scrolls;
  - waits are paced by what's on screen instead of fixed delays.

## [1.1.0] - 2026-10-09

### Added

- A prominent disclosure with a consent gate, for Google Play's accessibility policy: Reel
  Pilot does nothing until you agree.
- Optional volume-key controls: Volume Down for next, Volume Up for previous.

### Removed

- The `SYSTEM_ALERT_WINDOW` ("draw over other apps") permission. The controls are now
  accessibility overlays, so the app requests no permissions at all.

## [1.0.0] - 2026-07-04

### Added

- First release: a floating play button in Instagram DM chats and a ‹ › ✕ pill in the
  full-screen viewer, to step through the reels and posts other people shared with you.
- Diagnostics screen.

[unreleased]: https://github.com/r4reetik/reel-pilot/compare/v2.0.0...HEAD
[2.0.0]: https://github.com/r4reetik/reel-pilot/releases/tag/v2.0.0
