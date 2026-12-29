# Security Policy & Architecture — MR Connect

## Core Safeguards
1. **Zero Password Handling:** MR Connect has no email/password login fields and never requests, stores, logs, or transmits Google passwords.
2. **Official OAuth 2.0:** Authentication uses Jetpack Credential Manager with Firebase Auth Google Sign-In. Desktop `client_secret` JSON files are never embedded in the APK.
3. **Strict Multi-Tenant Isolation:** Every Firestore collection is scoped under `/users/{userId}/...` with zero-trust `firestore.rules` enforcing ownership, field types, string size caps, immutable `createdAt`/`userId`, server timestamps (`<= request.time`), and terminal session state locking (`DENIED`/`ENDED`/`REVOKED`).
4. **Hardware-Backed Encryption:** Ephemeral session tokens and device IDs use Android Keystore AES-256-GCM via `SecureTokenStore`.
5. **Pairing Code Hardening:** 6-digit codes generated with `SecureRandom`, single-use lifecycle (`ACTIVE -> CLAIMED/REVOKED/EXPIRED`), 5-minute TTL, and sliding-window rate limiting.
6. **Consent Enforcement:** Every screen-sharing session requires explicit Android `MediaProjection` consent plus an ongoing visible foreground notification with a one-tap **Stop Sharing** button.
7. **Diagnostic Redaction:** `DiagnosticSanitizer` scrubs passwords, bearer tokens, OAuth secrets (`GOCSPX-*`), API keys (`AIza*`), JWTs, and emails before writing to Room or sending to AI analysis.
8. **Secrets Hygiene:** `.gitignore` blocks `.env`, `*.jks`, `debug.keystore`, `*-debug.log`, and `client_secret*.json`.

## Credential Exposure Reminder
Never paste Gmail passwords or Google Cloud OAuth `client_secret` files into chats, issues, or source repositories. Rotate any exposed credential immediately in Google Account / Google Cloud Console.
