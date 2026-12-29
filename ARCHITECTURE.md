# Architecture — MR Connect

MR Connect follows **MVVM + Clean Repository** architecture using Kotlin Coroutines, `StateFlow`, Jetpack Compose, and Material 3.

## Module Layout
- `com.example.auth` — Official Jetpack Credential Manager Google Sign-In (`GetSignInWithGoogleOption` / `GetGoogleIdOption`) and `NonCancellable` sign-out.
- `com.example.core` — App Check init (`configureAppCheck`), Android Keystore AES-256-GCM `SecureTokenStore`, `CryptoUtils` (`SecureRandom`, SHA-256, constant-time equals, `SlidingWindowRateLimiter`), `DiagnosticSanitizer`, `PermissionInspector`, `LauncherIconHelper`, `FeatureInfoCatalog`, `AppMetadata`.
- `com.example.data.model` — `@Keep` / `@IgnoreExtraProperties` Firestore models (`UserProfile`, `RegisteredDevice`, `PairingCodeRecord`, `ScreenSession`, `IceCandidateRecord`, `ConnectionAuditLog`, `UserSettingsCloud`).
- `com.example.data.remote` — `MrConnectRepository` bound strictly to `R.string.firestore_database_id` with structured JSON `handleFirestoreError`.
- `com.example.data.local` — Room `DiagnosticDatabase` (24-hour auto-pruned rolling history) and DataStore `PreferencesRepository`.
- `com.example.data.ai` — `AiDiagnosticsAnalyzer` powered by Firebase AI Logic (`gemini-4-carbon`, `ThinkingLevel.HIGH`, no `maxOutputTokens` cap, transient failover to `gemini-3.5-flash-lite`).
- `com.example.streaming` — `ScreenShareForegroundService` (`foregroundServiceType="mediaProjection"`), `LanFrameServer`, `LanFrameClient`, and `ScreenShareRuntimeHolder`.
- `com.example.ui` — `MrConnectViewModel`, obsidian liquid-glass theme system (4 presets), lifecycle-aware `MatrixRainBackground`, `DropletInfoButton` + `LiquidInfoOverlay`, and screens (`AuthScreen`, `GiveAccessScreen`, `TakeAccessScreen`, `SettingsScreen`, `DiagnosticsScreen`).

## Known Android Platform Limitations
- **MediaProjection Consent:** Android strictly requires fresh system consent per capture session and forbids secret background restart after force-stop or revoke.
- **Launcher Icon Switching:** Android does not allow replacing launcher bitmaps with arbitrary gallery files at runtime; MR Connect supports compiled `activity-alias` themes and pinned shortcuts, while custom picked photos update only the in-app badge preview.
- **Cross-Network WAN Relay (TURN):** Direct low-latency frame streaming works over shared Wi-Fi / LAN (`ip:port`). Across separate NAT/cellular networks, a self-hosted TURN/SFU WebRTC server (e.g., coturn + LiveKit) is recommended for full WAN relay.
