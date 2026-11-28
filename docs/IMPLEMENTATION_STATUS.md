# QRShield Implementation Status & Feature Matrix

**Updated:** 2026-11-28  
**Android Package:** `com.aistudio.qrshield.k7x9mp` (Kotlin, Jetpack Compose M3, Room, Tink, CameraX/ML Kit + ZXing)  
**Verification:** `compile_applet` APK build succeeded; `gradle :app:testDebugUnitTest` passed **89 / 89 tests** across **16 test suites** (`0 failures`, `0 errors`).

---

## 1. Six Standout Features + Core Architecture Status

| Feature / Subsystem | Status | Implementation Location | Notes & Verification |
|---|---|---|---|
| **Core Scanner + Result + Threat Ops + History + Guard** | **COMPLETE** | `ScannerScreen`, `ResultScreen`, `ThreatOpsScreen`, `HistoryScreen`, `GuardPolicyScreen` | All original tabs, themes (Obsidian / Daylight), Noisy-OR formula card, N12 QR-Auth, N13 TOCTOU re-check, audit chain + ECDSA checkpoints, Demo Lab, and EN/HI localization preserved. |
| **Role-Based Access & Clean UI (`User` / `Analyst` / `Admin`)** | **COMPLETE** | `GuardPolicyScreen`, `ResultScreen`, `ThreatOpsScreen`, `ToolkitScreen`, `TrustedSpotsScreen` | Raw diagnostics, N12 issuer signer console, dry-run policy simulator, X-Ray frame timing, Citations `[1–40]`, and raw audit/checkpoint signatures are restricted to `Admin`; private keys & PIN hashes never appear on screen. Verified in `SecurityUiBoundaryTest` (6 tests). |
| **Toolkit Tab + Help Chips + Decorative QRShield Style** | **COMPLETE** | `ToolkitScreen`, `QRShieldDecorations.kt` | 5th navigation tab (`Toolkit`) with 2x3 feature grid, `"?"` plain-word help chips on every new screen, EN/HI strings, TalkBack descriptions, >= 48 dp touch targets, `Reduced Motion` support, `SecurityCrestEmblem`, and `ShieldLatticeDivider`. |
| **Shared Multi-Pass QR Decoder** | **COMPLETE** | `MultiPassQrDecoder.kt` | Multi-pass pipeline (Original -> Contrast Stretch -> Downscaled/Upscaled 2x -> Rotated 90°/25° -> Inverted) using ML Kit primary + ZXing multi-reader/GlobalHistogram fallback; caps frame budget & 8 codes/frame; tags every result with `Source` (`Camera`, `Gallery`, `Shared`, `Clipboard`). Verified in `Stage1ToolkitAndDecoderTest` (6 tests). |
| **Feature 1: Live X-Ray Scan** | **COMPLETE** | `ScannerScreen.kt`, `LiveXRayOverlay.kt` | Simultaneous live tracking overlay for up to 8 QR codes anchored by SHA-256 payload hash, Safe/Risky/Blocked badges + 3-word reasons, tap-to-open result (zero auto-open), overlap/nested sticker banner, and phone-measured p50/p95/FPS telemetry in `Admin` Guard console. Verified in `Stage2LiveXRayTest` (9 tests). |
| **Feature 2: Trusted Spots & Swap Alarm** | **COMPLETE** | `TrustedSpotMatcher.kt`, `TrustedSpotsScreen.kt`, `TrustedSpotDialogs.kt` | Save spots (`name`, registrable domain, address SHA-256 fingerprint, optional ~100 m coarse location stored strictly on-device), compare subsequent scans (match / path change / red **Swap Alarm** + warning haptic on domain change), log spot events to audit log, and show plain disclaimer. Verified in `Stage4TrustedSpotsTest` (8 tests). |
| **Feature 3: Share-to-Check** | **COMPLETE** | `AndroidManifest.xml`, `ShareIntakeHandler.kt`, `ShareToCheckDialogs.kt` | Handles `ACTION_SEND` (`text/plain`, `image/*`), `ACTION_SEND_MULTIPLE` (`image/*`), Android Photo Picker (zero storage permission), and tap-only clipboard check. Strictly validates MIME, caps images at 16 MB & batches at 5 images, time-bounds decoding in RAM, fails safely on corrupt/oversized files, and surfaces per-candidate verdicts. Verified in `Stage3ShareAndScoringTest` (9 tests). |
| **Feature 4: Spot the Scam** | **COMPLETE** | `spot_the_scam_items.json`, `SpotTheScamEngine.kt`, `TrickVisualExplainer.kt`, `SpotTheScamScreen.kt` | 5-round sessions from **64 EN/HI synthetic items** across Easy/Medium/Hard (including safe-but-odd and subtle scam hard cases), reveal tied live to `DetectionEngine.analyze(...)` findings (`0` divergence across all 64 items), 3-panel drawn Canvas trick explainer, streaks/fun badges, and privacy-safe score sharing. Verified in `Stage6SpotTheScamTest` (7 tests). |
| **Feature 5: Family Guard & Read-Aloud** | **COMPLETE** | `FamilyGuardHelper.kt`, `FamilyGuardScreen.kt`, `ElderModeDialogs.kt` | Guardian PIN (salted digest) / Biometric lock, 4-button calm Elder Mode home (Scan, Check Photo, Read Last Result, 1930 Helpline dialer), EN/HI `TextToSpeech` availability check & safe summary readout (never speaks raw URLs), Share-to-Family defanged card, and persistent `"Never share an OTP or UPI PIN with anyone."` notice. Verified in `Stage5FamilyGuardTest` (11 tests). |
| **Feature 6: Verified Poster Studio** | **COMPLETE** | `VerifiedPosterStudioEngine.kt`, `VerifiedPosterStudioScreen.kt` | 5-step wizard: (1) HTTPS site, (2) Keystore-AES-GCM sealed Ed25519 key pair + PBKDF2/AES-GCM passphrase backup + Rotate/Revoke, (3) `/.well-known/qrshield-keys.json` host instructions, (4) SSRF-safe live site verification gate, (5) Print-ready **A4 PDF** (`PdfDocument` + vector fallback), **PNG**, and **SVG** poster exports + optional calendar expiry reminder + honest business disclaimer. Verified in `Stage7And8PosterAndPrivacyTest` (5 tests). |
| **Unifying Privacy Center** | **COMPLETE** | `PrivacyExportHelper.kt`, `GuardPolicyScreen.kt`, `QRShieldViewModel.kt` | On-device per-feature storage breakdown, sanitized user-initiated JSON export via `FileProvider` (explicitly excluding PIN hashes/salts & private keys), and full data purge (scans, spots, lists, PINs, scam stats, poster vault, reset audit genesis). |

---

## 2. Detector Capability Matrix

| ID | Family | Status | Data Source | Runs Where |
|---|---|---|---|---|
| Q1–Q8 | A: QR-Native / Payload | REAL | Decoded QR payload, multi-code count (`<= 8`), sticker overlap flag | ONDEVICE |
| L1–L16 | B: Lexical & Homograph | REAL | RFC 3986 / IDNA normalizer, UTS #39 confusables, Damerau-Levenshtein, Shannon entropy | ONDEVICE |
| D4, D5, D8 | C: Domain (On-Device) | DEGRADED | Local abused-hosting list, compact Tranco subset, Room history | ONDEVICE |
| D1_RDAP / N1_DNS / R5_SANDBOX / V1_VISUAL | C/D/F/H Server Checks | DISABLED | Require remote RDAP/DNS/headless browser backend (excluded from Noisy-OR & confidence) | SERVER (OFF) |
| T4 | E: TLS / Transport | REAL | URI scheme + TLS leaf SHA-256 captured during N13 fetch | ONDEVICE |
| C14, C16 | G: Content / Download | REAL | Executable file extension & webhook exfil match | ONDEVICE |
| I5 | I: Local Lists | REAL / DISABLED | Room `list_entries` (`DISABLED` when empty) | ONDEVICE |
| X2, X5, N12_AUTH | J: Context & N12 Auth | REAL | Room prior hits, device posture, Ed25519 `QrAuthVerifier` | ONDEVICE |
| N13_TOCTOU | Open-Time Gate | REAL | Live SSRF-safe 3s re-fetch diff + fail-closed `WARN` | ONDEVICE GATE |
