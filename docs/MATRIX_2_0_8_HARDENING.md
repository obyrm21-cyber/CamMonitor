# Matrix 2.0.8 hardening notes

## Scope

This branch is based on the exact v2.0.8 release APK. The release asset SHA-256 recorded by GitHub is:

`b2865f542568fd975e0eb68ec4a36dbf4fada15885b30ba4bde3acac64068b7e`

The corresponding APK is the one supplied for the static audit. Changes here are made on a separate branch; the v2.0.8 tag and its release asset are not modified.

## Audio safety changes

- The audio route no longer raises `STREAM_VOICE_CALL` automatically. User volume is preserved.
- A connected headset/communication device is preferred; the built-in speaker is used only when no headset is available.
- WebRTC echo cancellation remains enabled. Alfred's inspected `googEchoCancellation=false` setting is intentionally not copied.
- Noise suppression remains off for ambient capture to preserve faint security-relevant room sounds; it remains on for PTT speech. Echo cancellation stays enabled in both profiles. Verify this trade-off on real target phones before a production release.
- Automatic gain control remains disabled.
- PTT half-duplex behavior, camera standby and wake-lock policy are not intentionally changed.
- The PCM callback remains diagnostic-only: it samples input level and does not retain or modify audio content.

## TURN credential handling

The prior release workflow generated `cammonitor.local.json` from GitHub repository secrets and compiled those values into the Android `AppConfig` constants. A secret stored in GitHub Actions is not protected once compiled into an APK.

This branch removes that secret-injection step from the official validation build and removes the legacy workflow that built a credential-bearing APK. CI explicitly rejects static ICE usernames/passwords, TURN URLs without a short-lived credential service, and any local override file.

**Trade-off:** until a trusted credential-issuing backend is implemented, official builds use public STUN only. Devices behind restrictive/symmetric NATs may fail to establish a peer connection. Do not restore static TURN credentials in `cammonitor.config.json`, `cammonitor.local.json`, Web Viewer config, or APK build arguments.

The correct future design is an authenticated HTTPS endpoint that issues short-lived TURN credentials per session, with rate limits, expiry, rotation and server-side provider secrets. The provider API key must remain server-side. This repository currently has no such credential broker, so this branch does not pretend to deliver dynamic TURN.

## Deferred feature scope

AI detection, continuous recording, event history and cloud playback are not added here. The current app deliberately pauses camera capture when no viewer is connected to reduce heat and battery wear. Adding persistent AI or recording without an explicit opt-in, retention policy, thermal controls and local privacy controls would violate that design.

## Required validation

CI runs Android JVM unit tests, Web Viewer config/unit tests and a debug APK build. These checks do not replace real-device testing for acoustic echo, ambient sound fidelity, headset routing, NAT traversal, battery drain or thermal behavior.
