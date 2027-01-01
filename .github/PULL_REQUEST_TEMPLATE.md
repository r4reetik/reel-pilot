<!--
Title: use a Conventional Commit, e.g. "fix: skip story replies when stepping back".
It becomes the squash-merge commit message. See CONTRIBUTING.md.
-->

## What and why

<!-- What does this change, and why? Link the issue it fixes: "Fixes #123". -->

## How it was tested

<!-- Device or emulator, Android version, Instagram version, and what you tried.
     For detection changes, say which chats you tested (one-to-one / group) and the control mode. -->

- Instagram version:
- Android version / device:

## Checklist

- [ ] `./gradlew testDebugUnitTest lintRelease assembleDebug assembleRelease` passes locally
- [ ] User-visible changes have an entry under **Unreleased** in `CHANGELOG.md`
- [ ] No names, usernames, message text or raw screen dumps in code, fixtures, screenshots or this PR
- [ ] Still no network access and no new permissions (or explained above why one is needed)
