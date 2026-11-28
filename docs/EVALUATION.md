# QRShield Measured Evaluation Report

**Updated:** 2026-11-28  
**Test Environment:** Local JVM + Robolectric SDK 35 (`gradle :app:testDebugUnitTest`)  
**Measured Artifacts:** `app/results/android_eval.json` and `detection_eval.json`  
**Calibration Status:** `none` — `"Rule-Based (Uncalibrated)"` (Noisy-OR fusion `1 - Π(1 - p_f)`; not trained on a statistical corpus).

---

## 1. Automated Test Suite Verification (89 / 89 Tests Passed across 16 Suites)

| Suite | Tests | Scope Covered | Result |
|---|---|---|---|
| `DetectionEngineTest` | 10 | Safe links, Cyrillic IDN homographs, `.apk` hard rule, `@` spoof, `javascript:`, shorteners, multi-QR inception, open Wi-Fi, allowlist priority, fail-closed empty input | Passed |
| `DetectionBatchEvalTest` | 1 | Offline batch evaluation across 105 normal URLs and 107 phishing URLs (`detection_eval.json`) | Passed |
| `CryptoAuditTest` | 2 | HMAC-SHA256 audit chain tamper rejection & ECDSA report signature tampering rejection | Passed |
| `SecurityAcceptanceTest` | 7 | SSRF IPv4/IPv6/Teredo/NAT64/6to4/metadata/obfuscated IP blocking, prod `fixtureHosts` rejection, checkpoint tail-deletion/rollback detection, pinned-key vs attacker-key report check, fail-closed error handling | Passed |
| `SecurityUiBoundaryTest` | 6 | Strict RBAC UI gating: `User`/`Analyst` screens hide Admin telemetry, N12 signer, citations & dry-run tools | Passed |
| `QrAuthAndToctouTest` | 4 | N12 Ed25519 sign/verify, tampered/expired/revoked/foreign-domain rejections, N13 real `HttpServer` TOCTOU flip & unreachable `WARN` | Passed |
| `QrRobustnessEvalTest` | 1 | Multi-pass QR robustness across clean, 160px downscaled, inverted, low-contrast, 90° rotated, noisy 1.5%, and 3-code multi-QR sheets (`app/results/android_eval.json`) | Passed |
| `Stage1ToolkitAndDecoderTest` | 6 | 5th Toolkit tab grid, EN/HI strings, help chip, `ScanSource` tagging, `MultiPassQrDecoder` inverted & multi-QR decoding | Passed |
| `Stage2LiveXRayTest` | 9 | Live X-Ray multi-code tracking stability (SHA-256), cap of 8 codes, overlap sticker banner, `Admin`-only p50/p95/FPS telemetry card | Passed |
| `Stage3ShareAndScoringTest` | 9 | Share-to-Check MIME/size/corrupt rejection, multi-QR batch decoding, Noisy-OR contribution breakdown, tap-only clipboard safety | Passed |
| `Stage4TrustedSpotsTest` | 8 | Trusted Spot save, ~100 m coarse rounding, same-domain match, subpath note, domain-mismatch Swap Alarm, delete & audit log integration | Passed |
| `Stage5FamilyGuardTest` | 11 | Guardian PIN salted hashing/verify, Elder Mode lock, 4-button home UI, EN/HI spoken summaries (never reading raw URLs), OTP warning, 1930 dialer intent | Passed |
| `Stage6SpotTheScamTest` | 7 | 64-item bilingual EN/HI synthetic dataset validation + zero-divergence check confirming every reveal matches `DetectionEngine.analyze(...)` + 3-panel explainer & game UI | Passed |
| `Stage7And8PosterAndPrivacyTest` | 5 | Refusing unverified poster signing, real local HTTP server Step 4 verification -> A1/A2 poster scan -> 1-char tamper `AX_INVALID` -> rotate/revoke, A4 PDF/PNG/SVG export, sanitized Privacy Export excluding PIN hashes/keys | Passed |
| `ExampleRobolectricTest` | 2 | Android app name & ZXing bitmap encode/decode round-trip | Passed |
| `ExampleUnitTest` | 1 | Unit test harness check | Passed |

---

## 2. Measured Multi-Pass QR Robustness & Latency (`app/results/android_eval.json`)

Measured via `QrRobustnessEvalTest` over 10 QR payloads (`benign`, `risky`, `malicious`) plus a 3-code composite page (`Safe + Risky + Blocked`):

| Metric | Measured Value | Scope & Condition |
|---|---|---|
| Clean QR Decode (`320x320`, Level M) | **10 / 10 (100%)** | `MultiPassQrDecoder.decodeBitmapSync` (ZXing) |
| Downscaled `160x160` Decode | **10 / 10 (100%)** | `MultiPassQrDecoder` upscaling + hybrid/global binarizer |
| Inverted (`white-on-dark`) Decode | **10 / 10 (100%)** | Recovered by `DecodePass.INVERTED` |
| Low-Contrast (`95..175` gray span) Decode | **10 / 10 (100%)** | Recovered by `DecodePass.CONTRAST` percentile stretch |
| Rotated `90°` Decode | **10 / 10 (100%)** | Recovered cleanly |
| Salt-and-Pepper Noise (`1.5%`) Decode | **2 / 10 (20%)** | Honest limit when unfiltered random noise hits dense finder modules |
| 3-Code Composite Page Decode (Safe + Risky + Blocked) | **3 / 3 (100%) in 23 ms** | `LIVE_FRAME` pass decoded all 3 simultaneously |
| Multi-Pass Decode Latency (`p50` / `p95`) | **21 ms / 38 ms** | Measured on headless JVM (`System.nanoTime()`) |
| `DetectionEngine` Scoring Latency (`p50` / `p95`) | **1 ms / 7 ms** | Rule-based on-device engine (`calibration_mode = none`) |

## 3. Offline URL Triage Benchmark (`detection_eval.json`)

Measured via `DetectionBatchEvalTest` with default `PolicySettings` and empty allow/block lists (text-only offline evaluation):
- **Normal URLs (`105` tested):** `101 SAFE`, `4 RISKY`, `0 BLOCKED` (**3.8% false positive rate**, e.g., `login.microsoftonline.com` flagged as unfamiliar login path because full cloud Tranco/RDAP feeds are `DISABLED` offline).
- **Phishing URLs (`107` tested):** `98` caught (`32 BLOCKED`, `66 RISKY` -> **91.5% detection rate**), `9` missed (`8.4%`), median latency **1 ms**.

## 4. Honest Hardware & Scope Limits
- **Live Camera FPS:** CameraX preview + ML Kit `LIVE_FRAME` hardware FPS requires a physical Android camera sensor and is measured dynamically on-device inside `LiveXRayMetricsTracker` (shown in `Admin` Guard telemetry); no fabricated phone FPS figures are reported from JVM tests.
- **Offline Capabilities:** Server-dependent checks (`D1_RDAP`, `N1_DNS`, `R5_SANDBOX`, `V1_VISUAL`) are reported `DISABLED` and omitted from probability and confidence.
