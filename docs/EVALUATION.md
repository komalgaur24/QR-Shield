# QRShield Measured Evaluation Report

**Evaluation Date:** 2026-11-22  
**Test Environment:** Local JVM + Robolectric SDK 35 (`gradle :app:testDebugUnitTest`)  
**Measured Artifact:** `app/results/android_eval.json`  
**Calibration Status:** `none` — `"Rule-Based (Uncalibrated)"` (hand-weighted Noisy-OR fusion, not trained or calibrated against a labeled phishing corpus).

---

## 1. Automated Test Suite Verification (27 Tests Executed)

| Suite | Scope Covered | Result |
|---|---|---|
| `DetectionEngineTest` (10 tests) | Clean Tranco URLs, Cyrillic IDN homographs, `.apk` sideload hard rule, `@` userinfo spoof, `javascript:` block, shorteners & strict mode, multi-QR inception, open Wi-Fi, allowlist priority, fail-closed blank payload | Passed |
| `CryptoAuditTest` (2 tests) | HMAC-SHA256 chain tamper detection & ECDSA report signature rejection on modified JSON | Passed |
| `SecurityAcceptanceTest` (7 tests) | SSRF IPv4/IPv6/Teredo/NAT64/6to4/metadata/obfuscated decimal-octal-hex blocking, DNS-to-private & `fixtureHosts` prod rejection, audit chain edit/insert/reorder/middle-delete/tail-delete detection via signed checkpoint, pinned-key vs attacker-key report check, injected failure fail-closed `RISKY`, zero substring shortcuts (`"download"`, `"examplebank"`), regression parity | Passed |
| `QrAuthAndToctouTest` (4 tests) | N12 Ed25519 sign/verify + canonical fragment strip, tamper/exp/kid/foreign-domain/expired/revoked/offline-missing rejections, signed-malicious anti-bypass, N13 real `HttpServer` post-scan weaponization flip detection & unreachable fail-closed timeout | Passed |
| `QrRobustnessEvalTest` (1 test) | End-to-end ZXing QR bitmap generation, scaling/noise robustness, latency, false-positive count across 10 curated payloads | Passed |
| `ExampleRobolectricTest` (2 tests) | Android resource `app_name == "QRShield"` & ZXing bitmap round-trip | Passed |
| `ExampleUnitTest` (1 test) | Basic JVM harness check | Passed |

---

## 2. Measured Robustness, Latency & Accuracy (`app/results/android_eval.json`)

Measured across **10 synthetic test payloads** (3 benign including N12 Ed25519-signed & benign `"download"` path, 2 risky, 5 malicious):

| Metric | Measured Value | Honest Scope / Limitation |
|---|---|---|
| Clean QR Bitmap Decode (`320x320`, Level M, ZXing) | **10 / 10 (100%)** | Synthetically rendered bitmaps, not live camera perspective photos |
| Downscaled QR Decode (`160x160`, nearest-neighbor) | **10 / 10 (100%)** | Clean contrast without motion blur |
| Pixel-Noise Decode (`1.5%` salt-and-pepper noise) | **2 / 10 (20%)** | Unfiltered `HybridBinarizer` degrades sharply when random noise corrupts finder/timing patterns on dense QR matrices |
| Benign False Positives (including `"download-guide"` & N12 signed) | **0 / 3 (0%)** | Verified specifically on non-abusive paths |
| Exact Tier Match vs Reference (`expected_verdict_matches`) | **9 / 10** | Single-family typosquat+TLD without path lure classified `RISKY` (`>= RISKY` threshold met) |
| On-Device Engine Latency (`p50` / `p95`) | **2 ms / 24 ms** | Measured on local JVM test host; warm/cold device numbers not benchmarked on physical hardware |

---

## 3. Explicit Limitations (Honest Reporting)
1. **No Live Field Dataset Evaluation:** Because no external PhishTank / OpenPhish / Tranco batch evaluation dataset is bundled in this Android workspace, no precision/recall/AUC/ECE claims against live internet traffic are made.
2. **Backend Detections Disabled Offline:** `D1_RDAP`, `N1_DNS`, `R5_SANDBOX`, `V1_VISUAL`, and external threat feeds (`I1–I4`) operate with status `DISABLED` (`0.0` score, excluded from confidence) in this standalone Android build.
3. **Rule-Based Uncalibrated Scoring:** Risk scores reflect deterministic heuristic fusion and should be interpreted alongside the explicit evidence findings, N12 issuer authenticity status, and N13 live open-time re-check diffs.
