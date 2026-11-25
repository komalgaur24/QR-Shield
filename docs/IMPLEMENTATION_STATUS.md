# QRShield Implementation Status & Reality Audit

**Audit Date:** 2026-11-22  
**Target Platform in Workspace:** Native Android App (`com.aistudio.qrshield.k7x9mp`, Kotlin + Jetpack Compose)  
**Workspace Scope Note:** This repository contains ONLY the Android application module (`:app`) and `docs/`. There is no Python FastAPI backend, MongoDB database, Docker Compose stack, or React Web UI in this workspace; accordingly, cloud-only backend detectors are explicitly reported as `DISABLED` (`status = "DISABLED"`) rather than simulated or omitted silently.

---

## 1. Initial Defects Eliminated (R1–R7 & Security Fixes)

1. **Substring / Fictional Brand Shortcuts Removed (`DetectionEngine.kt`)**:
   - Removed `"examplebank"` from `defaultProtectedBrands` and `"example.com"`/`"examplebank.com"` from `trancoCompactSet`.
   - Restricted `C14` to executable file extensions (`.apk`, `.exe`, `.scr`, `.iso`, `.msi`, `.bat`, `.ps1`, `.dmg`, `.vbs`) at the path suffix—never substring matching `"download"`.
   - Restricted `L10` so path-only brand tokens trigger only when paired with credential path tokens (`login`, `auth`, `verify`, `otp`, `pin`, etc.).
2. **Explicit `DISABLED` Capability Reporting & Confidence Exclusion (R2)**:
   - Server-only detectors (`D1_RDAP`, `N1_DNS`, `R5_SANDBOX`, `V1_VISUAL`, and `I5_LOCAL` when rules are empty) emit explicit `DetectorStatus.DISABLED` findings (`score = 0.0`, `confidence = 0.0`) and are excluded from Noisy-OR probability, `triggeredCount`, and confidence aggregation.
3. **Demo Mode Isolation & Honest Uncalibrated Labels (R3, R6)**:
   - Removed automatic seeding of synthetic `examplebank.com` and `evil-quish-demo.tk` list rules from `QRShieldRepository`. Empty DB starts empty with real zero counts.
   - Tagged Demo Lab scans (`isDemo = true`) with visible `"DEMO DATA"` pills across `ResultScreen`, `HistoryScreen`, and `ThreatOpsScreen`.
   - Displayed `"Preliminary · On-Device"` vs `"Live Re-Checked (N13)"` and `"Rule-Based (Uncalibrated)"` (`calibrationMode = "none"`, `attributionMethod = "linear_contributions"`).
4. **Fail-Closed Per-Family Error Handling (R5)**:
   - Each detector family executes inside `runFamilySafely`; any exception marks `incompleteAnalysis = true`, emits a `DEGRADED` error finding, and fails closed to at least `RISKY`.
5. **Security & Cryptography Upgrades (`SsrfSafeHttpClient`, `CryptoAuditManager`, `ReportGenerator`, `QRShieldRepository`)**:
   - **SSRF Guard**: Single-resolve DNS validation checking all returned A/AAAA records + pinned-IP raw/TLS socket with SNI (`SNIHostName`) and HTTPS hostname verification (`endpointIdentificationAlgorithm = "HTTPS"`), blocking loopback, RFC 1918 private, CGNAT, link-local/metadata (`169.254.169.254`), ULA, Teredo, 6to4 private, NAT64 private, IPv4-mapped/compat IPv6, and obfuscated decimal/octal/hex IPv4 literals. `fixtureHosts` is rejected whenever `productionMode = true`.
   - **Audit Checkpoints**: Every audit block append signs a monotonic ECDSA checkpoint (`AuditCheckpointEntity`), enabling `verifyChain()` to detect edits, insertions, reordering, middle deletions, AND tail deletions / rollbacks.
   - **Pinned `kid` Report Verification**: `ReportGenerator` + `CryptoAuditManager` verify manifest SHA-256 and pin `REPORT_SIGN_KID` against the device public key, separating pinned signer authenticity from unpinned integrity-only checks.
   - **Time-Limited Overrides**: Analyst overrides carry a 15-minute TTL (`overrideExpiresAtMillis`).

---

## 2. Detector Capability Matrix

| ID | Family | Status | Data Source | Runs Where |
|---|---|---|---|---|
| Q1–Q8 | A: QR-Native / Payload | REAL | Decoded QR payload, CameraX/ML Kit multi-code count, sticker flag | ONDEVICE |
| L1–L16 | B: Lexical & Homograph | REAL | RFC 3986 / IDNA normalizer, UTS #39 confusables, Damerau-Levenshtein, Shannon entropy | ONDEVICE |
| D4, D5, D8 | C: Domain (On-Device) | DEGRADED | Local abused-hosting list, compact 16-domain Tranco subset, Room history | ONDEVICE |
| D1_RDAP | C: Domain (RDAP/WHOIS) | DISABLED | Requires external RDAP server | SERVER |
| N1_DNS | D: DNS / Network | DISABLED | Requires passive DNS / ASN lookup service | SERVER |
| T4 | E: TLS / Transport | REAL | URI scheme check + leaf cert SHA-256 captured during N13 fetch | ONDEVICE |
| R5_SANDBOX | F: Redirect / Cloaking | DISABLED | Headless multi-UA cloaking offline (`N13_TOCTOU` runs live on open) | SERVER / GATE |
| C14, C16 | G: Content / Download | REAL | Executable file extension & webhook exfil endpoint match | ONDEVICE |
| V1_VISUAL | H: Visual Similarity | DISABLED | Requires headless browser screenshot & logo gallery | SERVER |
| I5 | I: Local Lists | REAL / DISABLED | Room `list_entries` (`DISABLED` when empty) | ONDEVICE |
| X2, X5, N12_AUTH | J: Context & N12 Auth | REAL | Room prior hits, device posture, RFC 8032 Ed25519 QR-Auth verification | ONDEVICE |
| N13_TOCTOU | F/G/E: Open-Time Gate | REAL | Live SSRF-safe 3s re-fetch comparing cert, domain, form actions, password inputs, DOM hash | ONDEVICE GATE |

---

## 3. Subsystem Implementation Summary

| Subsystem | Status | Notes |
|---|---|---|
| Camera & Image QR Scanner | REAL | CameraX `LifecycleCameraController` + `MlKitAnalyzer`; Photo Picker + ML Kit + ZXing fallback |
| Local Persistence | REAL | Room v2 (`scans`, `audit_logs`, `audit_checkpoints`, `verdict_history`, `list_entries`) + DataStore |
| Audit Chain & Checkpoints | REAL | Android Keystore HMAC-SHA256 blocks + ECDSA P-256 signed monotonic checkpoints |
| Report Signing | REAL | SHA-256 manifest + ECDSA P-256 (`kid`) signature; authenticity vs integrity-only separation |
| SSRF Guard (`SsrfSafeHttpClient`) | REAL | Single-resolve validation + pinned-IP socket + SNI + max-5 redirect validation |
| N12 QR-Auth (`QrAuthVerifier`) | REAL | Ed25519 (`Tink`) over `QRS1` canonical input + `.well-known/qrshield-keys.json` + Guard Tester Console |
| N13 TOCTOU Gate (`ToctouGate`) | REAL | 3s open-time re-fetch + diff dialog + fail-closed `WARN` + `VerdictHistoryEntity` timeline |
| Cloud Server / Playwright | DISABLED | Not present in Android-only workspace |
