# MR Connect — Personal Remote Device Connectivity

**Developer:** Sajan Rana  
**Email:** sajanrana602@gmail.com  
**Contact:** +91 74489689173  
**Category:** Personal Remote Device Connectivity & Consent-Based Screen Sharing

MR Connect lets an owner securely link two personally owned Android devices under their own Google account and share one device's screen with explicit OS consent.

## Key Features
- **Official Google OAuth 2.0 Sign-In** via Android Jetpack Credential Manager (zero password inputs or storage).
- **GIVE ACCESS:** Device registration, live OS permission monitoring dashboard, expiring 6-digit one-time pairing codes (5-min TTL, rate-limited), explicit incoming request approval, and real `MediaProjection` foreground screen sharing service with persistent notification and instant **Stop Sharing** button.
- **TAKE ACCESS:** Pairing code verification, authenticated direct LAN frame stream viewer (`ip:port` + ephemeral token verified against SHA-256 hash), fullscreen mode, measured RTT latency, FPS, resolution, duration timer, and disconnect controls.
- **SETTINGS:** Google account management, connected device management, streaming quality/FPS presets, 4 obsidian liquid-glass theme presets, Matrix falling terminal rain performance controls, adaptive Icon & Badge Studio (Photo Picker + `activity-alias` launcher switching + pinned shortcuts), battery optimization guidance, privacy/security panel, and full About MR Connect info.
- **24-Hour Rolling Diagnostics & High-Thinking AI Audit:** Room-backed sanitized local logs with search, severity filters, copy/export, clear confirmation, and real-time Gemini high-thinking (`gemini-4-carbon`, `ThinkingLevel.HIGH`) analysis via Firebase AI Logic + App Check.

## Documentation
- [BUILD_INSTRUCTIONS.md](BUILD_INSTRUCTIONS.md)
- [ARCHITECTURE.md](ARCHITECTURE.md)
- [SECURITY.md](SECURITY.md)
- [CHANGELOG.md](CHANGELOG.md)
- [TEST_REPORT.md](TEST_REPORT.md)
- [LICENSE](LICENSE)

## Note on GitHub Export
This workspace does not have authenticated GitHub credentials or `git` push access configured. To publish to a **private** repository (`mr-connect-android`):
1. Export or open the project locally.
2. Verify `.gitignore` excludes `.env`, `debug.keystore`, `*.jks`, and `client_secret*.json`.
3. Create a private repository named `mr-connect-android` on GitHub and push from your local machine.
