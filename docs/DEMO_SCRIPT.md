# QRShield End-to-End Live Demo Script

> **Honesty Rule:** Live scans show **"Preliminary · On-Device"**; synthetic demo cases show **"DEMO DATA"**; Spot the Scam dataset items are clearly marked **SYNTHETIC TRAINING DATA**; backend telemetry, N12 issuer keys, and audit-chain internals remain cleanly hidden unless the Admin role is selected.

---

## Scene 1 — Instant Safe, Risky & Blocked Triage (Scan Tab + Result Screen)
1. Open QRShield (**Obsidian Dark** theme by default; toggle to **Daylight** via the top header moon/sun icon or **Guard** tab).
2. Tap **Demo Lab** on the **Scan** screen to inspect scannable QR cases (tagged `DEMO DATA`):
   - **Safe Wikipedia link:** Opens `ResultScreen` with `SAFE` (`ALLOW`), Noisy-OR probability formula breakdown & top contributing family, 10-node `ShieldLatticeCanvas`, and `Open Destination` action.
   - **Cyrillic IDN Homograph / `.apk` Sideload / `@` Userinfo Spoof:** Shows `BLOCKED` (`HIGHLY_MALICIOUS`), red haptic pattern, highlighted spoof span / confusable code points, and `DO NOT OPEN`.
   - **Role Switcher (`Guard` tab):**
     - As **User**: `BLOCK` is locked (cannot be overridden); backend diagnostics, citations, dry-run simulator, N12 Signer Console, and raw X-Ray timing metrics stay hidden.
     - As **Analyst**: Gains a **15-minute Override** option on `BLOCK` results with mandatory justification (>= 10 characters) + `BiometricPrompt` logged to the tamper-evident audit chain.
     - As **Admin**: Unlocks **Admin · N12 Issuer QR-Auth Console**, **Dry-Run Policy Simulator**, **Local-Only N12 Switch**, **Live X-Ray Telemetry (p50/p95/FPS)**, **Audit Checkpoint Signature Details**, and **Citations [1–40]**.

## Scene 2 — Feature 1: Live X-Ray Scan (Multi-Code Overlay)
1. Open the **Toolkit** tab -> tap **Live X-Ray** (or switch on the **Live X-Ray** toggle in **Scan**).
2. Point the camera at a printed sheet containing **3 QR codes** side-by-side (e.g., 1 safe link, 1 URL shortener, 1 `.apk` / homograph link).
3. **What happens:**
   - All detected codes appear simultaneously with **green (safe)**, **amber (risky)**, or **red (blocked)** tracking badges and 3-word reasons (`Looks fine`, `Short link`, `Malicious file`), tracked smoothly by payload SHA-256 (up to 8 codes per frame).
   - If 2+ overlapping or adjacent codes suggest a pasted sticker, a top banner warns: *"Several codes here, one may be a sticker."*
   - Tapping any badge opens its full `ResultScreen` — nothing ever opens automatically.
   - *(Admin mode in **Guard** displays live measured p50 ms, p95 ms, and FPS captured on this phone.)*

## Scene 3 — Feature 2: Trusted Spots & Swap Alarm
1. Scan a legitimate merchant/canteen code -> on `ResultScreen`, tap **"Save this spot"** (for example `"College canteen menu"`, optionally attaching coarse location rounded to ~100 m).
2. Visit **Toolkit** -> **Trusted Spots** to inspect saved spots or tap **"Check Now"** directly on a spot.
3. Rescan the **same domain**: shows green **"Matches the code you saved here"**.
4. Scan a QR pointing to a **different domain** at that spot: fires the red **Swap Alarm** (`WARN` or stricter, distinct warning haptic, logged to `audit_logs`), with the clear note *"This detects a changed code, not a malicious one."*

## Scene 4 — Feature 3: Share-to-Check (Images, Multi-Images, Text & Clipboard)
1. In any messaging/gallery/email app (e.g., WhatsApp or Google Photos), tap **Share -> QRShield** on a suspicious screenshot or text message (or use **Toolkit -> Share-to-Check** via Photo Picker or **Check clipboard**).
2. QRShield validates MIME type, size (`<= 16 MB`), and decode time budget in RAM via `MultiPassQrDecoder` (Original, Contrast-Enhanced, Downscaled/Upscaled, Rotated 90°/25°, Inverted) without requesting storage permissions.
3. Multi-QR screenshots show a per-code verdict picker badge list (`Source: Shared` / `Gallery` / `Clipboard`). Corrupt or oversized files fail safely with a plain message.

## Scene 5 — Feature 4: Spot the Scam (Interactive 5-Round Game)
1. Open **Toolkit -> Spot the Scam** (64 bilingual EN/HI synthetic scenarios across **Easy**, **Medium**, **Hard**, including safe-but-odd and ordinary-looking scam hard cases).
2. Read the story and defanged address -> choose **Open**, **Be careful**, or **Don't open**.
3. On reveal, see your answer compared directly with `DetectionEngine`'s real verdict and detector clues plus a 3-panel drawn **How this trick works** visual diagram.
4. Complete 5 rounds to view streaks, badges (explicitly marked *for fun and learning, not a certification*), and **Share my score** (zero personal data).

## Scene 6 — Feature 5: Family Guard & Elder Mode (English + Hindi)
1. Open **Toolkit -> Family Guard** -> set a 4–6 digit Guardian **PIN** (salted digest stored locally), choose **English** or **Hindi** speech, and turn on **Elder Mode** (automatically sets Strict Mode ON & blocks shorteners).
2. The home screen switches to 4 large calm buttons: **Scan**, **Check Photo**, **Read Last Result aloud**, and **Call 1930 Cyber Helpline** (plus *"Never share an OTP or UPI PIN with anyone"*).
3. Tap **Read aloud** to hear the plain, safe spoken summary (never reading raw malicious URLs aloud). Attempting to exit Elder Mode prompts for the Guardian PIN or Biometric unlock.

## Scene 7 — Feature 6: Verified Poster Studio
1. Open **Toolkit -> Verified Poster Studio** (`"?"` help chip available on every screen).
2. **Step 1:** Enter your `https://` website address, poster title, and validity period.
3. **Step 2:** Generate an **Ed25519** key pair (private key encrypted in `AndroidKeyStore` AES-GCM vault; optional PBKDF2 + AES-GCM passphrase backup; Rotate & Revoke controls).
4. **Step 3:** Copy `/.well-known/qrshield-keys.json` public JWK file and host it on your HTTPS server or static host.
5. **Step 4:** Tap **"Test my site"** (fetches via `SsrfSafeHttpClient` and verifies your active public key is live; signing is strictly refused before Step 4 succeeds).
6. **Step 5:** Tap **"Create Verified Poster"** -> exports **A4 PDF**, high-res **PNG**, and vector **SVG** (plus optional 7-day calendar expiry reminder), with *"A signature proves the owner of this domain issued this code. It does not prove the business is honest."*

## Scene 8 — Privacy Center & Verified Cleanup
1. Open **Guard** -> scroll to **Privacy Center & Local Data**.
2. Inspect exact local record counts and tap **"Export my data"** (shares a sanitized JSON bundle via `FileProvider` excluding PIN hashes/salts and private keys) or **"Delete all data"** to wipe scans, spots, lists, PINs, scam streaks, poster keys, and reset the audit genesis block.
