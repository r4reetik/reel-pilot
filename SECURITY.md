# Security policy

## Reporting a vulnerability

Please **don't open a public issue** for a security problem. Report it privately through
GitHub instead: on the repository's **Security** tab choose **Report a vulnerability**, or go
straight to
[github.com/r4reetik/reel-pilot/security/advisories/new](https://github.com/r4reetik/reel-pilot/security/advisories/new).

Include what you found, the Reel Pilot version (bottom of its Settings screen), the Android
version, and steps or a proof of concept if you have one. You'll get an answer within a few
days. Once a fix is released, the advisory is published with credit to you, unless you'd
rather stay anonymous.

## Supported versions

Only the latest release gets security fixes. Update before reporting if you can.

## What Reel Pilot can and can't do

This helps judge what is in scope:

- **No network access.** The app doesn't request the `INTERNET` permission, so Android won't
  let it open network connections. It has no analytics, crash reporting or ads, and no
  networking libraries.
- **No runtime permissions.** Its only capability is the accessibility service you enable
  yourself. The service is scoped to Instagram (`com.instagram.android`) and stays inert until
  you accept the in-app disclosure.
- **On-device only.** It reads Instagram's on-screen view hierarchy to find shared reels and
  injects taps and scrolls only when you press one of its controls. Nothing is stored except
  its own settings, which are excluded from cloud backup and device transfer.

In scope: anything that would let Reel Pilot, or another app through it, read or act on
more than that, such as leaking screen content outside the device or to other apps, acting
without a user action, exported components that others can abuse, or a release build that
doesn't match this source.

Out of scope: vulnerabilities in Instagram, Android or the accessibility framework
themselves (report those to Meta or Google), and anything that needs a rooted or already
compromised device.

## Verifying a download

Every GitHub release lists a `SHA256SUMS.txt` and the SHA-256 fingerprint of the signing
certificate. Check the APK with `sha256sum -c SHA256SUMS.txt` and
`apksigner verify --print-certs reel-pilot-vX.Y.Z.apk`.
