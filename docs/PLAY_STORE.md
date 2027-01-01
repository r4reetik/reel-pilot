# Publishing Reel Pilot on Google Play

What it takes to publish Reel Pilot on Google Play, and the exact answers for the Console's
forms. Policies checked on 1 January 2027, build **2.0.0**.

**Verdict: the app is ready to upload.** Lint shows 0 errors, the release bundle builds, the app
requests no permissions, and the disclosure, consent and Play's technical requirements are in
place. What's left needs you:

- the two decisions in section 1;
- a public address for the privacy policy;
- the Play Console paperwork, including the accessibility declaration with a **video**, and a
  **14-day closed test with 12 testers** if your developer account is a new personal one.

Play is stricter than GitHub and F-Droid about apps like this one. Read the risks in
[section 7](#7-risks-most-serious-first) before you start.

---

## 1. Decisions to make before the first upload

1. **Package name `com.r4reetik.reelpilot` is permanent.** It appears in the Play URL
   (`play.google.com/store/apps/details?id=com.r4reetik.reelpilot`) and can never change
   after the first upload. Keep it only if you're happy with your handle in it.
2. **Signing (recommended: give Play your release key).** Play re-signs every install with the
   key it holds. When you create the app, the Console offers to generate a new one. Choose
   **Use a different key** and upload the release key that already signs the GitHub APKs
   instead. Then Play, GitHub and F-Droid installs are the same app and can update each
   other, and one developer-verification registration covers all three. With a key generated
   by Google, people have to uninstall to switch between them. This can't be changed after
   the first release.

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
| Contact email | *you choose* | **Public**, and Play requires one. Use an address you're happy to publish |
| Privacy policy URL | *where you host `docs/privacy-policy.html`* | Public |
| Developer name | *your Console name* | Public |
| EU trader status (Digital Services Act) | *you declare it* | A trader's address, phone and email are shown to EU users; a non-trader gets a "not a trader" note on the listing |
| Requires Android | 13 and up (`minSdk 33`) | Older phones can't install it |
| Download size | ≈ 1.5 MB | |
| App permissions | **None** | The accessibility binding belongs to the system, not the app |
| Data safety | "No data collected", "No data shared" | Section 5 |
| Content rating | Expected Everyone / PEGI 3 | From the questionnaire |
| Ads / in-app purchases | No / No | |
| System Settings → Accessibility list | **Reel Pilot** — *Step through reels shared with you in Instagram chats.* | `accessibility_service_summary` |
| Reel Pilot's page in Accessibility settings | The full description plus a **Settings** link into the app | `accessibility_service_description` |
| Version | from `version.properties` | Every upload needs a higher code; `scripts/release.sh` takes care of it |

---

## 3. How the app meets Play's rules

| Rule | How |
|---|---|
| **Target API level.** New apps and updates must target API 36 since 31 August 2026 | `targetSdk 36` |
| **AccessibilityService, disclosure.** Apps that aren't accessibility tools need a prominent disclosure inside the app, in its normal flow, that says what is accessed and why | The first onboarding screen, before the user is sent to Android's settings (`ui/privacy/Disclosure.kt`). Android's own description page says the same (`accessibility_service_description`) |
| **AccessibilityService, consent.** An affirmative action; leaving the screen is not consent | **Agree** / **No thanks**. Until Agree the service ignores every event, reads nothing and draws nothing. Consent can be withdrawn in Settings → Privacy |
| **AccessibilityService, automation.** Apps may not plan and carry out actions on their own; fixed, rule-based steps the user asks for are allowed | One press, one step: the next or previous shared reel. Nothing runs on a timer, and there's no AI |
| **AccessibilityService, tool flag.** `isAccessibilityTool` is only for apps made for people with disabilities | Not set |
| **Privacy policy** in the Console and inside the app | `docs/privacy-policy.html`, and Settings → Privacy in the app |
| **Data safety** | No data leaves the phone: no internet permission, no backup, no device transfer. Diagnostics hides all text from Instagram |
| **16 KB memory pages** | Nothing to align: release builds contain no native code |
| **Least access** | The service only receives events from `com.instagram.android`, and sees key presses only while the volume-key option is on |

---

## 4. The checklist

### Before you build the upload
- [ ] Make the decisions in section 1.
- [ ] **Test the release on your phone.** Run play, ← and →, ✕, "Unreacted only" in a one-to-one
      chat, and a group chat. Also turn on **volume keys** and, in a shared reel, try Volume
      Down, Volume Up, and holding a key (it should change the volume).
- [ ] Publish `docs/privacy-policy.html` at a public address, e.g. with GitHub Pages (repository
      Settings → Pages → deploy from `main`, folder `/docs`): it's then at
      `https://r4reetik.github.io/reel-pilot/privacy-policy.html`.
- [ ] Release the version with `scripts/release.sh` (see [RELEASING.md](RELEASING.md)), then
      download the **play-bundle** artifact from that run of the Release workflow (Actions →
      Release → the run → Artifacts). It holds `app-release.aab`, signed with the release key,
      and `mapping.txt`. Only stable versions have one: a pre-release shares its versionCode
      with the final release, and Play accepts each versionCode once.

### Play Console account
- [ ] Developer account and identity verification completed. The package name and its key are
      registered for Android's developer verification when you create the app, which also
      covers the GitHub and F-Droid installs if Play holds the same key (section 1).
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
      If Play holds a different key than your GitHub APKs, uninstall the sideloaded copy first.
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
  > use ← → on the bar to step between reels. The demo video in the Accessibility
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
  4. Instagram, a chat, the **play button**: the reel opens. Tap **→** and **←** on the
     bar.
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
  > • Two control styles: a small floating button and bar you can drag anywhere, or your
  >   volume keys with nothing drawn on screen.
  > • Tap → twice to skip ahead; an arrow turns grey when you reach the newest or oldest reel.
  > • "Unreacted only": in one-to-one chats, step through just the reels you haven't reacted to yet.
  > • Posts too, if you like: turn on "Detect posts" to step through shared posts as well.
  > • Only reels shared with you — ones you sent, quoted replies and story reactions are skipped.
  > • Shows the reaction you left on each reel.
  >
  > Private by design: Reel Pilot has no internet access, collects no data, and has no ads
  > or analytics.
  >
  > How it uses the AccessibilityService API: Reel Pilot needs Android's Accessibility service
  > to read the open Instagram chat (which reels and posts were shared with you, and any
  > reaction on them) and, when you press a control, to tap and scroll so Instagram opens the
  > next or previous one. It works only inside the Instagram app, asks for your consent
  > first, and nothing it reads is stored or leaves your phone.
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
     messages, user-triggered only, and no Instagram branding.
2. **Accessibility declaration rejected.** This usually comes down to a weak disclosure or
   video. The disclosure is policy-shaped, so record the video exactly as scripted above.
3. **Trademark / impersonation.** The app says it isn't affiliated with Instagram or Meta, uses
   none of their artwork, and has its own look (black and yellow signs, see [DESIGN.md](DESIGN.md);
   before 2.0.0 the colours were close to Instagram's gradient). Keep it that way in new
   graphics. The name still contains "Reel", and the listing copy already follows the rules.
4. **Instagram UI changes.** An update can rename the view-ids Reel Pilot relies on.
   Fixing one is usually a one-line change in `IgIds.kt` (see [INSTAGRAM_UI.md](INSTAGRAM_UI.md)), but expect to ship occasional updates.
5. **Android 17 Advanced Protection.** Phones with it turned on allow only dedicated
   assistive apps to use Accessibility. Onboarding explains this.
6. **Target SDK.** Play usually raises the required level every 31 August, so expect to need 37
   by **31 August 2027**. Before raising `targetSdk`, test holding a volume key on Android 17:
   it restricts changing the volume from the background, more strictly for apps that target
   it. (With target 36 it works on Android 17.)
