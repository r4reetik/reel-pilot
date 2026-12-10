# Publishing Reel Pilot on Google Play

> **Not in use.** Reel Pilot is released on GitHub (and F-Droid, see [F-DROID.md](F-DROID.md)),
> not on Google Play. This review is kept for if that changes. To go back to Play, the release
> workflow would also need to build the bundle again (`bundleRelease`), and Play's upload key
> could be the same as the GitHub release key, so the two kinds of install can update each other.

Pre-launch review, 15 October 2026, build **1.5**. Since then the version lives in
`version.properties` and releases are cut with `scripts/release.sh` (see
[RELEASING.md](RELEASING.md)); the checklist below still applies to every Play upload.

**Verdict: the build is ready to upload.** Lint shows 0 errors. The release bundle builds,
is 16 KB-aligned and requests no permissions. A fresh install runs the disclosure and
onboarding without crashes. What's left:

- three decisions for you (below);
- one real-phone check (volume keys);
- Play Console paperwork, including a **14-day closed test** if your developer account is
  new.

---

## 1. Decisions to make before the first upload

1. **Brand colours (recommended: change them).** The icon, the play button and the in-app
   accents use a purple → pink → orange gradient. `colors.xml` even calls it
   "Instagram-inspired". Next to a play triangle and the word "Reel", a reviewer or Meta
   could read it as implying a link to Instagram. That's Play's Impersonation policy and
   Meta's brand rules. A distinct palette removes the risk. The colours live in a few
   places, so it's a one-pass change:
   - `res/values/colors.xml`
   - `ui/theme/Color.kt`
   - `drawable/ic_launcher_background.xml`
   - `docs/privacy-policy.html`
   - `store/*.svg` (then re-render the store graphics)
2. **Package name `com.r4reetik.reelpilot` is permanent.** It appears in the Play URL
   (`play.google.com/store/apps/details?id=com.r4reetik.reelpilot`) and can never change
   after the first upload. Keep it only if you're happy with your handle in it.
3. **Public version name.** Users see the `version` from `version.properties` (e.g. 1.6.0)
   under *About this app*. The `versionCode` is derived from it (major × 10000 + minor × 100
   + patch) and only ever grows.

---

## 2. Everything users and reviewers will see

| Where it shows | Current value | Notes |
|---|---|---|
| Store app name | `Reel Pilot: DM Reel Stepper` | 27 of 30 characters |
| Name on the phone / launcher | `Reel Pilot` | `app_name` |
| Icon | `fastlane/metadata/android/en-US/images/icon.png` (512×512) | Same artwork as the adaptive launcher icon. Play rounds the corners itself |
| Feature graphic | `fastlane/metadata/android/en-US/images/featureGraphic.jpg` (1024×500) | No transparency, as Play requires |
| Phone screenshots | `fastlane/metadata/android/en-US/images/phoneScreenshots/` (1344 wide, JPEG) | Play allows at most 2:1. Only Reel Pilot's own screens |
| Short description | *Step through reels friends shared in your chats — next, previous, no scrolling.* | 79 of 80 characters |
| Full description | Section 6 below | |
| Category / tags | Tools | Pick tags in the Console |
| Contact email | *you choose* | **Public.** Use an address you're happy to publish |
| Privacy policy URL | *where you host `docs/privacy-policy.html`* | Public |
| Developer name | *your Console name* | Public |
| EU trader status (Digital Services Act) | *you declare it* | A trader's address, phone and email are shown to EU users; a non-trader gets a "not a trader" note on the listing |
| Requires Android | 13 and up (`minSdk 33`) | Older phones can't install it |
| Download size | ≈ 1.8 MB | |
| App permissions | **None** | The accessibility binding belongs to the system, not the app |
| Data safety | "No data collected", "No data shared" | Section 5 |
| Content rating | Expected Everyone / PEGI 3 | From the questionnaire |
| Ads / in-app purchases | No / No | |
| System Settings → Accessibility list | **Reel Pilot** — *Step through reels shared with you in Instagram chats.* | `accessibility_service_summary` |
| Reel Pilot's page in Accessibility settings | The full description plus a **Settings** link into the app | `accessibility_service_description` |
| Version | from `version.properties` | Every upload needs a higher code; `scripts/release.sh` takes care of it |

---

## 3. What this pre-launch pass changed

**Policy and privacy**

- **Diagnostics hides chat contents in release builds.** The hidden maintenance screen
  used to dump up to 40 characters of every piece of on-screen text (your DMs) and let you
  copy it. Using accessibility data that way isn't covered by the disclosure. Release builds
  now show text only as its length. View-ids, classes and bounds, which are all a fix needs,
  are unchanged.
- **Nothing leaves the phone, backups included.** Android's cloud backup and the transfer
  to a new phone are both off, so the privacy policy's "nothing leaves your phone" is
  literally true. A new phone also re-shows the disclosure before anything is read.
- **Better presence in Android's Accessibility settings.** The app now has a one-line
  summary there, and a **Settings** link into the app.
- **Screen-reader labels** on the play button, ‹, ›, ✕ and the reaction slot. TalkBack
  activates the play button the same way a tap does.

**Performance (battery)**

- **Adaptive background check.** The check that decides where you are (chat, reel, or
  elsewhere) used to ask Instagram 4 questions every 150 ms while you were in DMs, about
  27 calls a second while you watched a reel.
- It now runs every 150 ms only right after a screen change, and every 450 ms once
  settled. A steady screen is re-confirmed with 1–2 lookups.
- Measured on the emulator: about 2 checks a second instead of about 7, and roughly 5×
  fewer calls into Instagram.
- Screen changes still register immediately: the button replaces the pill 0.5 s after Back.

**User experience**

- **Play with no shared reel on screen** now finds the most recent one above, instead of
  buzzing and doing nothing.
- **Tapping play again while it's searching** stops the search.

**Cleanup**

- Removed the stock Android-robot icon bitmaps (never shown on Android 13+), plus unused
  template strings and colours.
- Lint: 0 errors. The remaining warnings are style suggestions and newer library versions.

---

## 4. The checklist

### Before you build the upload
- [ ] Make the three decisions in section 1.
- [ ] **Test the release on your phone.** Run play, ‹ and ›, ✕, "Unreacted only" in a one-to-one
      chat, and a group chat. Also test **volume keys**: Settings → Volume keys on, then in
      a shared reel try Volume Down, Volume Up, and holding a key. The emulator can't
      produce real key presses. If volume keys don't work, switch that toggle off for v1
      rather than ship it broken.
- [ ] Put your contact email into `docs/privacy-policy.html` (replace
      `[your contact email]`). Host it at a public URL, such as GitHub Pages.
- [ ] Create the upload key, and back up the `.jks` file and its passwords somewhere safe:
      ```
      keytool -genkeypair -v -keystore ~/keys/reel-pilot-upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
      ```
- [ ] `cp keystore.properties.example keystore.properties`, then fill it in. The file is
      git-ignored. (For CI-built releases, store the key as GitHub Actions secrets instead;
      see [RELEASING.md](RELEASING.md).)
- [ ] Build the bundle with `./gradlew :app:bundleRelease`, or take the `.aab` from the
      GitHub Release that `scripts/release.sh` triggers. Locally the output is
      `app/build/outputs/bundle/release/app-release.aab`. Check it's signed with
      `keytool -printcert -jarfile app-release.aab`.

### Play Console account
- [ ] Developer account and identity verification completed.
- [ ] Declare your **EU trader status** (Digital Services Act). It decides which of your
      contact details EU users see (see section 2).
- [ ] **Personal account created after 13 Nov 2023:** production access needs a
      **closed test with ≥ 12 testers opted in for 14 consecutive days**. Start this as
      early as you can.

### Create the app
- [ ] App name `Reel Pilot: DM Reel Stepper`, default language English (US), **App**,
      **Free**.
- [ ] Accept the Developer Program Policies and US export-law declarations.

### App content (Policy → App content) — exact answers in section 5
- [ ] Privacy policy URL
- [ ] Ads: **No**
- [ ] App access
- [ ] Content rating questionnaire
- [ ] Target audience: **18 and over**
- [ ] Data safety
- [ ] Advertising ID: **No**
- [ ] Government / financial / health / news declarations: **No** to all
- [ ] **Accessibility API declaration**, with the video

### Store listing (Grow → Store presence → Main store listing)
- [ ] Name, short description and full description (section 6).
- [ ] Icon, feature graphic and the four screenshots from `fastlane/metadata/android/en-US/images/`.
- [ ] Category **Tools**, plus tags. Contact email (public). Website is optional.

### Release
- [ ] **Internal testing first.** It's instant and allows up to 100 testers. Install from
      Play and check:
      - onboarding **skips** "Allow restricted settings" (only sideloaded installs see it);
      - everything works with the Play-signed build.
      Uninstall your sideloaded copy first: the signatures differ.
- [ ] Closed test: 12+ testers for 14 days, then apply for production.
- [ ] Production: choose countries and start a **staged rollout** (e.g. 20%).
- [ ] Read the **pre-launch report**. Its robot can open the onboarding but can't switch on
      Accessibility, so a report that only shows onboarding is expected.

### After launch
- [ ] Watch Android vitals (crashes, ANRs) and reviews.
- [ ] When an Instagram update breaks detection, follow
      [INSTAGRAM_UI.md](INSTAGRAM_UI.md#when-instagram-changes-something), then ship the fix
      with `scripts/release.sh patch`.

---

## 5. Exact answers for the Console forms

**Data safety**
- Does your app collect or share any of the required user data types? **No.**
  - Screen content is processed only on the device and never leaves it. Play doesn't
    count that as "collected".
  - The app has no internet permission, and backup and transfer are off.
- Encryption in transit and deletion requests: not applicable, because nothing is
  collected.

**App access**
- Choose *All or some functionality is restricted* and add instructions (no credentials
  needed):
  > Reel Pilot has no account or login. It works inside the Instagram app, so testing needs
  > Instagram installed and signed in to any account that has a direct-message chat where
  > someone shared at least two reels. Open Reel Pilot, tap Agree, enable it in
  > Accessibility settings, open that chat in Instagram and tap the floating play button;
  > use ‹ › on the pill to step between reels. The demo video in the Accessibility
  > declaration shows the full flow.

**Content rating (IARC)**
- Category: *Utility, Productivity, Communication, or Other*.
- Answer **No** to violence, sexuality, language, controlled substances, gambling,
  user-to-user interaction or content sharing, location sharing, and digital purchases.
- Expected result: Everyone / PEGI 3.

**Target audience and content**
- **18 and over only.** This keeps the app out of the Families programme. Instagram is
  13+, but nothing here is designed for children.
- *Could your app unintentionally appeal to children?* **No.**

**Accessibility API declaration** (Sensitive app permissions)
- Reason: **App functionality**. Accessibility tool: **No**. Collects or shares personal
  data via the API: **No**.
- Description:
  > Reel Pilot uses the AccessibilityService API, limited to the Instagram app
  > (com.instagram.android), to read the on-screen content of a direct-message chat: which
  > reels and posts other people shared with the user, and whether the user has reacted to
  > them. Only when the user presses the play button, Next or Previous (or, if they enable
  > it, Volume Down/Up), it performs taps and scrolls so Instagram opens the next or
  > previous shared reel in its own viewer. Actions are deterministic and always
  > user-initiated; the app never acts on its own and can be stopped with ✕. All
  > processing happens on the device; the app has no internet permission, stores no data,
  > and excludes its settings from backups. A prominent in-app disclosure with Agree / No
  > thanks is shown before the user is sent to Accessibility settings, and consent can be
  > withdrawn in Settings → Privacy.
- **Video** (unlisted YouTube link, ~90 s, captions on). Keep Instagram content brief and
  out of focus.
  1. Fresh install, open the app: the disclosure. Scroll through it.
  2. Tap **No thanks**: the "stays inactive" message. Open Instagram: no controls appear.
  3. Back in the app: **Agree**, then **Open Accessibility settings**, and switch Reel
     Pilot on.
  4. Instagram, a chat, the **play button**: the reel opens. Tap **›** and **‹** on the
     pill.
  5. Reel Pilot → Settings → **Privacy**: show the disclosure again, then **Withdraw
     consent**. In Instagram again, the controls are gone.

---

## 6. Store listing copy

- **App name** (30): `Reel Pilot: DM Reel Stepper`
- **Short description** (80): `Step through reels friends shared in your chats — next, previous, no scrolling.`
- **Full description:**

  > Friends send you reels in a chat, and watching them means scrolling up, tapping one,
  > going back, scrolling again… Reel Pilot turns that into Next and Previous.
  >
  > • Open a reel from any chat, then step to the next or previous one people shared with
  >   you — each opens full screen.
  > • Two control styles: a small floating button and pill you can drag anywhere, or your
  >   volume keys with nothing drawn on screen.
  > • Tap › twice to skip ahead; the arrows dim when you reach the newest or oldest reel.
  > • "Unreacted only": in one-to-one chats, step through just the reels you haven't reacted to yet.
  > • Only reels shared with you — ones you sent, quoted replies and story reactions are skipped.
  > • Shows the reaction you left on each reel.
  >
  > Private by design: Reel Pilot has no internet access, collects no data, and has no ads
  > or analytics. It uses Android's Accessibility service only inside the Instagram app,
  > only to find shared reels and open the one you ask for, and only when you press a
  > control.
  >
  > Works with the Instagram app. Not affiliated with Instagram or Meta.

  Keep "automate", "bot" and "auto-scroll" out of every listing field. Mention Instagram
  only to say what the app works with, and never use its logo, glyph or "Insta"/"gram".

---

## 7. Risks, most serious first

1. **Instagram's terms of service (can't be removed).** Instagram's Terms §4.2 forbid
   accessing or collecting information "in an automated way without our express
   permission".
   - Reel Pilot reads Instagram's screen and taps on your command, on your device.
   - Google's Device and Network Abuse policy covers breaking another service's terms, so
     **if Meta complains, Google can remove the app**.
   - Mitigations already in place: no network, no data storage, no likes, follows or
     messages, user-triggered only, and no Instagram branding (see decision 1).
2. **Accessibility declaration rejected.** This usually comes down to a weak disclosure or
   video. The disclosure is policy-shaped, so record the video exactly as scripted above.
3. **Trademark / impersonation.** See decision 1 (colours). The listing copy already
   follows the rules.
4. **Instagram UI changes.** An update can rename the view-ids Reel Pilot relies on.
   Fixing one is usually a one-line change in `IgIds.kt` (see [INSTAGRAM_UI.md](INSTAGRAM_UI.md)), but expect to ship occasional updates.
5. **Android 17 Advanced Protection.** Phones with it turned on allow only dedicated
   assistive apps to use Accessibility. Onboarding explains this.
6. **Target SDK.** 36 meets Play's requirement until **31 Aug 2027**. Then it has to be 37:
   test Android 17's behaviour changes and bump `targetSdk`.
