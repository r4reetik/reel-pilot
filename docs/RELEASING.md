# Releasing Reel Pilot

This is the maintainer's guide to the release cycle, from changelog entry to a GitHub Release,
F-Droid and Google Play (once the app is listed there; see [F-DROID.md](F-DROID.md) and
[PLAY_STORE.md](PLAY_STORE.md)).

```text
PRs land on main            scripts/release.sh minor          tag v1.6.0 pushed
(each adds an Unreleased  → checks, bump, changelog,       → Release workflow: tests, signed
 changelog entry)            commit, tag, push                APK, checksums, GitHub Release
                                                                        ↓
                                     F-Droid (once listed) picks up the tag itself;
                                     Google Play: upload the run's play-bundle artifact
```

## Versions

The version lives in [`version.properties`](../version.properties) as a
[semantic version](https://semver.org): `version=MAJOR.MINOR.PATCH`.

- **PATCH:** bug fixes, including fixes for Instagram layout changes.
- **MINOR:** new features and options, behavior changes that stay compatible.
- **MAJOR:** changes users have to relearn, or dropping support (e.g. raising `minSdk`).

Android only installs an update whose `versionCode` is higher than the installed one's.
`app/build.gradle.kts` derives it from the version:

```text
versionCode = MAJOR × 10000 + MINOR × 100 + PATCH
```

| version | versionCode |
|---------|-------------|
| 1.5.0   | 10500       |
| 1.5.1   | 10501       |
| 1.6.0   | 10600       |
| 2.0.0   | 20000       |

So MINOR and PATCH must stay below 100; the build fails with a clear message otherwise (bump
the next part instead: 1.5.99 is followed by 1.6.0). A pre-release suffix doesn't change the
code: `1.6.0-rc.1` and `1.6.0` are both 10600.

`version.properties` also states the code as a literal `versionCode=` line, for F-Droid's
update checker, which reads files without running Gradle. The build fails if that line doesn't
match the version, and the release script writes both.

Versions 1.0 to 1.5 were shipped with two-part names and versionCodes 1 to 6. 1.5.0 maps to
10500, so every later build still installs as an update over them.

Check what the build will use with `./gradlew -q printVersion`. Don't edit
`version.properties` in pull requests; the release script owns it.

## Changelog discipline

[`CHANGELOG.md`](../CHANGELOG.md) follows [Keep a Changelog 1.1](https://keepachangelog.com/en/1.1.0/).

- Every pull request with a user-visible change adds a bullet under **Unreleased**, in the
  right subsection: Added, Changed, Deprecated, Removed, Fixed or Security.
- Write for users: what changed for them, not how. Name the Instagram version for layout fixes.
- Empty subsections are fine. At release time the script moves the Unreleased notes into a
  `## [X.Y.Z] - YYYY-MM-DD` section, drops the subsections that stayed empty, and puts a fresh,
  empty Unreleased template back.
- The script also maintains the links at the bottom. It reads the repository URL from the
  `[unreleased]: https://github.com/<owner>/<repo>/...` line, so keep that line (and fix it if
  the repository moves).
- A release with an empty Unreleased section is refused unless you pass
  `--allow-empty-changelog`.

`scripts/changelog-section.sh 1.6.0` prints one version's notes. The release workflow uses it
for the GitHub release notes. For stable releases the release script also writes the notes as
plain text, cut to F-Droid's 500 characters with a link to the full notes, to
`fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`: F-Droid's "What's new".

## Cutting a release

Before the first release, do the [one-time setup](#one-time-setup-signing-secrets).

Requirements: you're on `main`, the working tree is clean, `main` is not behind `origin`, and
`JAVA_HOME` points at JDK 21 (see [CONTRIBUTING.md](../CONTRIBUTING.md#development-setup)) for
the build checks.

```sh
scripts/release.sh patch --dry-run   # show the plan, file diffs, commit and tag; change nothing
scripts/release.sh patch             # 1.5.0 -> 1.5.1
scripts/release.sh minor             # 1.5.1 -> 1.6.0
scripts/release.sh major             # 1.6.0 -> 2.0.0
scripts/release.sh minor --no-push   # commit and tag locally, push later yourself
scripts/release.sh 1.7.0             # an explicit version also works
```

What `scripts/release.sh` does, in order:

1. **Preflight:** a git repo with commits; clean working tree; on `main` (or any branch with
   `--allow-branch`); no merge or rebase in progress; if there's an `origin` remote, fetch it
   and refuse if the branch is behind or the tag already exists there; refuse if the tag exists
   locally. If the GitHub CLI (`gh`) is installed and signed in, it warns when the signing
   secrets are missing from the repository.
2. **Plan:** computes the next version from `version.properties`, prepares the new
   `version.properties` and `CHANGELOG.md`, prints the plan and the tag message, and asks for
   confirmation (`--yes` skips the question; without a terminal `--yes` is required).
3. **Checks:** `./gradlew testDebugUnitTest lintRelease assembleRelease` (`--skip-checks` to skip).
4. **Release:** writes the two files (and F-Droid's changelog file), commits `chore(release): vX.Y.Z`, creates the annotated
   tag `vX.Y.Z` whose message is the version's changelog notes, and pushes the branch and tag
   together with `git push --atomic` (unless `--no-push`).
5. Prints the links to the running workflow and the release page.

If anything fails before the commit, the files are restored and nothing has changed. If
the push fails, the commit and tag stay local and the script prints the command to retry the
push and the command to undo.

| Option | Effect |
|--------|--------|
| `-n`, `--dry-run` | Show everything, change nothing (no fetch either; it asks the remote read-only) |
| `--no-push` | Commit and tag locally only |
| `--skip-checks` | Skip the Gradle checks |
| `-y`, `--yes` | Don't ask for confirmation |
| `--allow-branch` | Release from a branch other than `main` (hotfixes) |
| `--allow-empty-changelog` | Release even with no Unreleased entries |
| `RELEASE_DATE=YYYY-MM-DD` | Date for the changelog heading (default: today) |

### Pre-releases

```sh
scripts/release.sh 1.6.0-rc.1   # then -rc.2, ...
scripts/release.sh 1.6.0        # the final release
```

A pre-release only bumps `version.properties`. The Unreleased notes stay where they are; they
become the tag message and the GitHub release notes, and the release is marked as a
pre-release. While the current version is a pre-release, `patch`/`minor`/`major` are refused;
name the next version explicitly.

A pre-release and its final release share a versionCode. Android still installs the final
release over the pre-release (an equal versionCode counts as a reinstall). F-Droid's recipe only
follows stable tags, so pre-releases are for people who install from GitHub.

## What CI does

**[CI](../.github/workflows/ci.yml)** runs on every push to `main` and every pull request:
Gradle wrapper validation, then `./gradlew testDebugUnitTest lintRelease assembleDebug assembleRelease` on JDK 21.
Test and lint reports (always) and the debug APK are kept as workflow artifacts for 14 days.
A newer push to the same pull request or branch cancels the older run.

**[Release](../.github/workflows/release.yml)** runs when a `v*.*.*` tag is pushed, or by hand
(Actions → Release → Run workflow, with an existing tag). It:

1. checks the tag name and that it equals `v` + `version.properties` at that commit;
2. fails right away, with instructions, if any signing secret is missing;
3. runs the unit tests;
4. decodes the release keystore to a temporary file, checks that the password and alias open
   it, and builds the APK and the bundle signed with it (the keystore file is deleted afterwards);
5. verifies the APK signature with `apksigner`;
6. builds the tag a second time, unsigned and in another folder, and checks that the two APKs
   are identical apart from the signature (`scripts/check-reproducible.py`; F-Droid depends on
   it);
7. renames the APK to `reel-pilot-vX.Y.Z.apk` (F-Droid's recipe downloads it by that name) and
   writes `SHA256SUMS.txt`;
8. keeps those plus the R8 `mapping.txt` as a workflow artifact for 90 days, and for stable
   versions the signed bundle for Google Play as another (`…-play-bundle`);
9. creates the GitHub Release with notes from `scripts/changelog-section.sh`, an install note,
   and the signing certificate's SHA-256 fingerprint. Tags with a suffix (`v1.6.0-rc.1`) are
   marked as pre-releases. If the release already exists (a re-run), its files and notes are
   replaced.

**[Dependabot](../.github/dependabot.yml)** opens weekly pull requests: one grouped PR for minor
and patch Gradle updates, separate PRs for major Gradle updates (AGP, Kotlin, …), and one
grouped PR for GitHub Actions.

## One-time setup: signing secrets

Release builds are signed with your **release key**. Android only updates an app from an APK
signed with the same key, so every release must use this key, forever: if it's lost, users have
to uninstall and reinstall to get updates.

1. **Create the release key** once, and keep the file and both passwords in a password manager.
   There's no way to recover a lost key.

   ```sh
   mkdir -p ~/keys
   keytool -genkeypair -v -keystore ~/keys/reel-pilot-release.jks -alias release \
     -keyalg RSA -keysize 4096 -validity 10000
   ```

2. **Local builds** (optional): copy `keystore.properties.example` to `keystore.properties`
   (git-ignored) and fill it in, or export the same environment variables CI uses:
   `REEL_PILOT_KEYSTORE_FILE`, `REEL_PILOT_KEYSTORE_PASSWORD`, `REEL_PILOT_KEY_ALIAS`,
   `REEL_PILOT_KEY_PASSWORD`. Each environment variable wins over its `keystore.properties`
   entry. With neither, release builds come out unsigned (`app-release-unsigned.apk`).

3. **GitHub Actions secrets.** The release workflow needs four repository secrets:

   | Secret | Value |
   |--------|-------|
   | `REEL_PILOT_KEYSTORE_BASE64` | the `.jks` file, base64-encoded |
   | `REEL_PILOT_KEYSTORE_PASSWORD` | the keystore password |
   | `REEL_PILOT_KEY_ALIAS` | the key alias, e.g. `release` |
   | `REEL_PILOT_KEY_PASSWORD` | the key password |

   Set them under Settings → Secrets and variables → Actions, or with the GitHub CLI. To paste
   the keystore by hand, copy its base64 form:

   ```sh
   base64 -i ~/keys/reel-pilot-release.jks | pbcopy   # macOS: now in the clipboard
   base64 -w0 ~/keys/reel-pilot-release.jks           # Linux: one line, copy it
   ```

   Or pipe it straight into `gh`, and let `gh` prompt for the rest so the passwords stay out
   of your shell history:

   ```sh
   base64 -i ~/keys/reel-pilot-release.jks | gh secret set REEL_PILOT_KEYSTORE_BASE64   # macOS
   base64 -w0 ~/keys/reel-pilot-release.jks | gh secret set REEL_PILOT_KEYSTORE_BASE64  # Linux
   gh secret set REEL_PILOT_KEYSTORE_PASSWORD   # prompts for the value
   gh secret set REEL_PILOT_KEY_ALIAS --body release
   gh secret set REEL_PILOT_KEY_PASSWORD        # prompts for the value
   gh secret list                               # should list all four
   ```

4. **Note the certificate.** Every release's notes show its "Signing certificate SHA-256".
   It identifies your builds from now on, and the F-Droid recipe needs it (lower case, no
   colons). You can also read it from the keystore:
   `keytool -list -v -keystore ~/keys/reel-pilot-release.jks -alias release`.

Repository settings that protect releases (in place since 2026-12-10; on a free account they
only work while the repository is public):

- **Private vulnerability reporting** is on (used by [SECURITY.md](../SECURITY.md)).
- Ruleset **Release tags**: only admins can create, move or delete `v*` tags, so only admins
  can trigger a signed release.
- Ruleset **main**: the "Test, lint, assemble" CI check must pass, and force pushes and
  deleting the branch are blocked. Admins can bypass it, which `scripts/release.sh` relies on
  to push the release commit straight to `main`.
- Optionally, move the four secrets into a `release` environment with required reviewers and
  add `environment: release` to the release job, so every signed build needs an approval.

## F-Droid

Once Reel Pilot is listed on F-Droid, a release needs nothing extra: F-Droid notices the new
stable tag, builds the app from source, and checks that its build is identical to
`reel-pilot-vX.Y.Z.apk` from the GitHub Release. If it is, F-Droid ships your signed APK, so
GitHub and F-Droid installs update each other. The listing comes from `fastlane/` in this
repository. Getting listed, and what to check, is in [F-DROID.md](F-DROID.md).

## Google Play

After a stable release, download the `…-play-bundle` artifact from the Release workflow's run
and upload its `app-release.aab` in the Play Console (Test and release → Production, or a
testing track first). Paste the version's notes as "What's new" (Play allows 500 characters, the
same as F-Droid, so `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt` fits). If a
release changes what the accessibility service reads or does, update the accessibility
declaration and the disclosure too. Getting listed is in [PLAY_STORE.md](PLAY_STORE.md).

## Hotfixes

The simple case: fix on `main` and run `scripts/release.sh patch`.

If `main` already has changes that aren't ready to ship, release the fix from a branch cut at
the last tag:

```sh
git switch -c hotfix/1.6.1 v1.6.0
git cherry-pick <fix-commit>            # or commit the fix here; add a Fixed entry to Unreleased
scripts/release.sh patch --allow-branch # releases v1.6.1 from this branch and pushes it
git switch main && git pull
git merge hotfix/1.6.1                  # bring the version and changelog back to main
git push
```

Git usually merges this cleanly. Afterwards, check that **Unreleased** keeps main's pending
entries (remove the hotfix entry if you cherry-picked the fix and its entry from main), the new
`## [1.6.1]` section sits below it, the links at the bottom include `[1.6.1]` with
`[unreleased]` comparing from `v1.6.1`, and `version.properties` says `1.6.1`. Resolve
`CHANGELOG.md` the same way if it does conflict. Then delete the hotfix branch.

## Recovering from a failed release

**The script failed before committing.** It restored `version.properties` and `CHANGELOG.md`;
nothing changed. Fix the cause and run it again.

**The push failed.** The commit and tag exist only locally. Retry the push with the command
the script printed, or undo:

```sh
git tag -d v1.6.0 && git reset --hard HEAD~1
```

**The Release workflow failed because of something outside the code** (missing or wrong
secrets, a flaky runner, a network hiccup): fix it, then re-run the failed run from the
Actions tab, or start it again for the same tag:

```sh
gh workflow run release.yml -f tag=v1.6.0
```

Re-running is safe; if the GitHub Release already exists, its files and notes are replaced.

**The tagged code itself is broken, and nothing was published** (no GitHub Release, and F-Droid
hasn't built it): delete the tag, fix the code, and tag the same version again on the fixed
commit. The release commit stays; `version.properties` already says 1.6.0.

```sh
gh release delete v1.6.0 --yes                    # only if a partial release was created
git push origin :refs/tags/v1.6.0                  # delete the remote tag
git tag -d v1.6.0                                  # delete the local tag
# commit the fix on main and push it, then re-create the tag with the same notes:
{ printf 'Reel Pilot 1.6.0\n\n'; scripts/changelog-section.sh 1.6.0; } |
  git tag --annotate --cleanup=verbatim --file - v1.6.0
git push origin v1.6.0                             # starts the Release workflow again
```

**A broken version was already published** (users downloaded it, or F-Droid built it): never
reuse its version number or tag. Mark the version in the changelog as
`## [1.6.0] - 2026-11-02 [YANKED]` (Keep a Changelog's convention), and ship the fix as the
next patch with `scripts/release.sh patch`. Installed copies only update to a higher
versionCode anyway.
