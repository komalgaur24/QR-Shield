# QRShield Android Design & Architecture

## Visual Concept: "The Shield & The Lattice"
QRShield pairs a security-ops **Obsidian** dark theme (default, `#070A12` canvas, `#22D3EE -> #7C5CFF` accents) with a clinical-lab **Daylight** light theme (`#F6F8FC` canvas, `#4F46E5 -> #0891B2` accents), using `Space Grotesk` for display headlines, `Inter` for UI copy, and `JetBrains Mono` for defanged URLs, Unicode code points, and SHA-256 / HMAC hashes.

## Easy User Access & Scanner Flow
1. **Scan Tab (Immediate Launch)**: Live CameraX `PreviewView` + `MlKitAnalyzer` (`COORDINATE_SYSTEM_VIEW_REFERENCED`) with tap-to-focus, torch, 1x/2x zoom, multi-QR inception detection (`Q2`), and a "Sticker?" physical-tamper toggle (`Q3/X1`). Includes one-tap **Photos** (Android Photo Picker -> ML Kit + ZXing fallback), **Paste URL** (explicit user action only), and **Demo Lab** (10 synthetic test cases with real scannable ZXing QR thumbnails), plus Share-Sheet (`ACTION_SEND` text/image), App Shortcuts, and Quick Settings Tile.
2. **Result & Proof Stage**: Interactive 3D-projected `ShieldLatticeCanvas` with 10 tappable orbiting family nodes, animated `RiskGauge`, `DefangedUrlCard` (registrable domain highlighted, UTS #39 confusables underlined), `FamilyRadarChart`, MITRE ATT&CK chain, Evidence Accordion with IEEE citations, ECDSA/HMAC signed JSON & HTML report export (`FileProvider`), and policy-enforced actions (`ALLOW`, 3-second countdown + typed `"OPEN"` interstitial for `WARN`, and non-overridable `BLOCK` for `User` role with `BiometricPrompt` + justification for `Analyst`/`Admin`).
3. **Threat Ops Console**: KPI bento grid, aggregate 10-family radar, top blocked domains, and tamper-evident HMAC-SHA256 audit hash-chain verifier.
4. **History & Guard/Policy**: Searchable Room-backed scan archive, RBAC role switcher, policy dry-run simulator, wildcard allow/blocklist editor, theme/reduced-motion/haptics controls, and English + Hindi (`values-hi`) localization.
