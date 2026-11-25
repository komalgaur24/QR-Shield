# QRShield N12 Issuer-Verified QR ("QR-Auth") Specification

## 1. Backward-Compatible Fragment Format
Standard QR readers treat URL `#fragments` strictly client-side and ignore unknown fragment parameters, allowing QRShield-signed links to scan cleanly on any device:

```
https://<host>/<path>?<query>#qrs=v1.<kid>.<iat>.<exp>.<sig_b64url>
```

- `v1`: Protocol version.
- `<kid>`: Key identifier inside the issuer's JWK set.
- `<iat>`, `<exp>`: Unix epoch seconds (`exp >= iat`).
- `<sig_b64url>`: Unpadded URL-safe Base64 encoding of the 64-byte RFC 8032 Ed25519 signature.

**Order of Operations (Critical):** `PayloadParser` extracts `#qrs=...` **before** stripping the fragment so URL normalization does not discard the signature, and computes `canonicalUrlWithoutFragment` for deterministic verification.

## 2. Canonical Signing Input
```
QRS1\n<canonicalUrlWithoutFragment>\n<kid>\n<iat>\n<exp>
```
Encoded as UTF-8 bytes and signed/verified using `com.google.crypto.tink.subtle.Ed25519Sign` / `Ed25519Verify`.

## 3. Issuer Key Discovery & Domain Binding
- Issuer publishes an RFC 8615 key set at:
  `https://<host>/.well-known/qrshield-keys.json` (or `https://<registrableDomain>/.well-known/qrshield-keys.json`)
- Payload schema (`QrShieldJwkSet`):
  ```json
  {
    "issuer": "developer.android.com",
    "keys": [
      {
        "kty": "OKP",
        "crv": "Ed25519",
        "kid": "issuer-key-2026",
        "x": "<32-byte-pubkey-b64url>",
        "not_before": 1760000000,
        "not_after": 1791536000,
        "status": "active"
      }
    ]
  }
  ```
- Fetches MUST use `SsrfSafeHttpClient` (`httpsOnly = true`) and respect the `Privacy: Local-Only` toggle (never making network calls when local-only mode is enabled).
- **Domain Binding**: `host == issuer || host.endsWith("." + issuer)`. Keys from an unrelated domain are rejected (`AX_INVALID`).

## 4. Authenticity States & Scoring Guardrail
- `A0_UNSIGNED`: Neutral (0 penalty).
- `A1_VERIFIED`: Valid Ed25519 signature, active key, within validity window, bound domain.
- `A2_VERIFIED_TRUSTED`: `A1_VERIFIED` with no hard rules and clean lexical/domain checks.
- `AX_INVALID`: Tampered URL/claims, expired, revoked, wrong `kid`, foreign domain, or offline unverifiable.
- **Anti-Bypass Rule**: Signed payloads NEVER override `DANGEROUS_SCHEME`, `DRIVE_BY_EXECUTABLE`, `IDN_HOMOGRAPH`, `USERINFO_SPOOF`, or >= 2 corroborating malicious families.
