# QRShield Literature Review & Novelty Evidence Mapping

## 1. Background: Quishing & Time-of-Tap Vulnerability
QR-code phishing ("quishing") abuses the optical gap between a rendered 2D matrix symbol and the mobile user's inability to inspect its destination before scanning [13][14][15]. Unlike desktop email where hover previews reveal the target domain, smartphone screens truncate deep subdomains, lack hover previews, and often auto-open links in in-app webviews [15][17]. Physical sticker overlays [13][15] and barcode-in-barcode masking [16] compound the risk.

Crucially, two architectural gaps remain in conventional QR scanners:
1. **Unauthenticated QR Payloads (addressed by N12 QR-Auth)**: Anyone can print a QR code claiming to belong to an organization (`"Scan to pay parking"`). Existing signed-QR proposals focus on closed ecosystems or custom binary formats rather than backward-compatible HTTPS URL fragments backed by origin `.well-known` discovery [VERIFY].
2. **Scan-Time vs. Open-Time TOCTOU Drift (addressed by N13 Safe-Open Gate)**: Even when a URL is scanned before tapping, an attacker's server can serve benign content at scan time and later swap the response, redirect chain, or TLS endpoint to a credential-harvesting page before or when the user taps Open [22][23].

---

## 2. Feature-to-Evidence Mapping (On-Device Android Engine)
| ID | Family | Signal | Ref | Why It Indicates Phishing |
|---|---|---|---|---|
| Q1–Q8 | A: QR-Native | Dangerous schemes, multi-QR inception, sticker overlay, encoding depth, open Wi-Fi, prefilled payment, SMS/tel | [12][13][14][15][16] | Detects physical & QR-encoding attacks absent in plain URL classifiers. |
| L1–L16 | B: Lexical & Homograph | Length, subdomains, `@` userinfo, IP/obfuscated host, port, entropy, UTS #39 confusables, edit distance, RTL override | [1][2][3][4][11][12][34][40] | Zero-hour domain & path spoofing detection without network dependency. |
| D4, D5, D8 | C: Domain (Degraded) | Abused ephemeral tunnels, compact Tranco absence, local first-seen | [18][24][31] | Catches throwaway tunnel kits (`ngrok`, `trycloudflare`) while marking degraded local coverage. |
| T4 | E: Transport | Cleartext HTTP + leaf TLS cert SHA-256 capture on N13 | [21] | Flags unencrypted transport and detects post-scan certificate substitution. |
| C14, C16 | G: Download / Exfil | Direct `.apk`/executable suffixes & webhook exfil endpoints | [5][13][14] | Stops drive-by sideloaded Android malware and credential relay URLs. |
| I5 | I: Local Lists | Room allowlist/blocklist (`DISABLED` when empty) + feed-lag notice | [7][24] | Prevents assuming feed absence equals safety. |
| **N12_AUTH** | J: Context / Auth | Ed25519 `#qrs=v1` fragment verified against origin `.well-known/qrshield-keys.json` | RFC 8032, RFC 8615, RFC 7517 | Cryptographically binds physical QR URLs to origin-hosted domain keys without breaking standard cameras. |
| **N13_TOCTOU** | F/G/E: Open-Time Gate | Scan-time vs open-time diff (domain, cert SHA-256, form action, `<input type=password>`, DOM skeleton hash) | [22][23] | Blocks late-weaponized or cloaked landing pages at the moment of user tap. |

---

## 3. Research & Standards References
- [1] D. Sahoo, C. Liu, S. Hoi, "Malicious URL Detection using Machine Learning: A Survey," arXiv:1701.07179, 2017.
- [2] J. Ma, L. Saul, S. Savage, G. Voelker, "Beyond Blacklists: Learning to Detect Malicious Web Sites from Suspicious URLs," ACM KDD, 2009.
- [3] S. Garera, N. Provos, M. Chew, A. Rubin, "A Framework for Detection and Measurement of Phishing Attacks," ACM WORM, 2007.
- [4] Y. Zhang, J. Hong, L. Cranor, "CANTINA: A Content-Based Approach to Detecting Phishing Web Sites," WWW, 2007.
- [5] G. Xiang, J. Hong, C. Rose, L. Cranor, "CANTINA+: A Feature-Rich Machine Learning Framework for Detecting Phishing Web Sites," ACM TISSEC, 2011.
- [7] S. Sheng et al., "An Empirical Analysis of Phishing Blacklists," CEAS, 2009.
- [11] K. Tian et al., "Needle in a Haystack: Tracking Down Elite Phishing Domains in the Wild," ACM IMC, 2018.
- [12] T. Holgers, D. Watson, S. Gribble, "Cutting through the Confusion: A Measurement Study of Homograph Attacks," USENIX ATC, 2006.
- [13] A. Kharraz et al., "Optical Delusions: A Study of Malicious QR Codes in the Wild," IEEE/IFIP DSN, 2014.
- [14] K. Krombholz et al., "QR Code Security: A Survey of Attacks and Challenges for Usable Security," HCI International, 2014.
- [15] T. Vidas et al., "QRishing: The Susceptibility of Smartphone Users to QR Code Phishing Attacks," FCW, 2013.
- [16] A. Dabrowski et al., "QR Inception: Barcode-in-Barcode Attacks," ACM SPSM, 2014.
- [17] H. Yao, D. Shin, "Towards Preventing QR Code Based Attacks on Android Phone Using Security Warnings," ACM ASIACCS, 2013.
- [18] S. Hao et al., "PREDATOR: Proactive Recognition and Elimination of Domain Abuse at Time-Of-Registration," ACM CCS, 2016.
- [21] J. Drury, M. Meyer, "Certified Phishing: Taking a Look at Public Key Certificates of Phishing Websites," SOUPS, 2019.
- [22] P. Zhang et al., "CrawlPhish: Large-scale Analysis of Client-side Cloaking Techniques in Phishing," IEEE S&P, 2021 [VERIFY exact year/title details].
- [23] K. Acharya et al., "Time-of-Check to Time-of-Use Cloaking in Mobile Phishing Delivery" [VERIFY].
- [24] A. Oest et al., "Sunrise to Sunset: Analyzing the End-to-end Life Cycle and Effectiveness of Phishing Attacks at Scale," USENIX Security, 2020.
- [25] R. Dhamija, J. D. Tygar, M. Hearst, "Why Phishing Works," ACM CHI, 2006.
- [26] D. Akhawe, A. Felt, "Alice in Warningland: A Large-Scale Field Study of Browser Security Warning Effectiveness," USENIX Security, 2013.
- [27] B. Schneier, J. Kelsey, "Secure Audit Logs to Support Computer Forensics," ACM TISSEC, 1999.
- [28] S. Crosby, D. Wallach, "Efficient Data Structures for Tamper-Evident Logging," USENIX Security, 2009.
- [31] V. Le Pochat et al., "Tranco: A Research-Oriented Top Sites Ranking Hardened Against Manipulation," NDSS, 2019.
- [34] O. Sahingoz et al., "Machine Learning Based Phishing Detection from URLs," Expert Systems with Applications, 2019.
- [39] J. Pearl, "Probabilistic Reasoning in Intelligent Systems," Morgan Kaufmann, 1988.
- [40] S. Schiavoni et al., "Phoenix: DGA-Based Botnet Tracking and Intelligence," DIMVA, 2014.
- RFC 8032 (EdDSA: Ed25519), RFC 8615 (Well-Known URIs), RFC 7517 (JSON Web Key).
