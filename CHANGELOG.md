# Changelog

## 1.0.0 — 2026-12-29
- Initial production build of **MR Connect** by Sajan Rana.
- Added official Google OAuth 2.0 sign-in via Jetpack Credential Manager.
- Added Give Access module: device registration, expiring 6-digit pairing codes, incoming consent banner, live Android permission monitoring dashboard, and real `MediaProjection` foreground screen sharing service with LAN streaming server.
- Added Take Access module: pairing code entry, consent session tracking, direct authenticated LAN stream viewer with fullscreen mode, RTT latency, FPS, resolution, and disconnect controls.
- Added Settings module: Google account management, connected device removal, streaming quality/FPS presets, 4 obsidian liquid-glass themes, lifecycle-aware Matrix rain animation modes, adaptive Icon & Badge Studio (Photo Picker + `activity-alias` + pinned shortcut), battery optimization guidance, privacy/security summary, and full About section.
- Added 24-hour rolling Room diagnostics with search, severity filters, copy/export, clear confirmation, and high-thinking Gemini AI audit (`gemini-4-carbon`, `ThinkingLevel.HIGH`) via Firebase AI Logic + App Check.
- Added hardened zero-trust `firestore.rules`, `firebase-blueprint.json`, `firestore.test.js`, and JVM unit tests.
