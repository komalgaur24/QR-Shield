package com.example.detection

import java.net.IDN
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.Locale

object PayloadParser {

    private val sensitiveParams = setOf(
        "token", "access_token", "auth", "code", "otp", "pin",
        "password", "passwd", "pwd", "secret", "session", "sid", "key", "cvv",
    )

    private val twoLevelPublicSuffixes = setOf(
        "co.uk", "org.uk", "gov.uk", "ac.uk",
        "co.in", "org.in", "gov.in", "ac.in", "net.in",
        "com.au", "net.au", "org.au", "edu.au",
        "co.jp", "ne.jp", "or.jp",
        "com.br", "com.mx", "co.za", "co.kr",
    )

    // Subset of UTS #39 confusables commonly used in QR homograph spoofing (Ref [12])
    private val confusableMap: Map<Char, Pair<String, String>> = mapOf(
        '\u0430' to ("Cyrillic" to "a"),
        '\u0435' to ("Cyrillic" to "e"),
        '\u043E' to ("Cyrillic" to "o"),
        '\u0440' to ("Cyrillic" to "p"),
        '\u0441' to ("Cyrillic" to "c"),
        '\u0443' to ("Cyrillic" to "y"),
        '\u0445' to ("Cyrillic" to "x"),
        '\u0456' to ("Cyrillic" to "i"),
        '\u0458' to ("Cyrillic" to "j"),
        '\u04BB' to ("Cyrillic" to "h"),
        '\u0410' to ("Cyrillic" to "A"),
        '\u0412' to ("Cyrillic" to "B"),
        '\u0415' to ("Cyrillic" to "E"),
        '\u041A' to ("Cyrillic" to "K"),
        '\u041C' to ("Cyrillic" to "M"),
        '\u041D' to ("Cyrillic" to "H"),
        '\u041E' to ("Cyrillic" to "O"),
        '\u0420' to ("Cyrillic" to "P"),
        '\u0421' to ("Cyrillic" to "C"),
        '\u0422' to ("Cyrillic" to "T"),
        '\u0425' to ("Cyrillic" to "X"),
        '\u03B1' to ("Greek" to "a"),
        '\u03BF' to ("Greek" to "o"),
        '\u03B9' to ("Greek" to "i"),
        '\u03BA' to ("Greek" to "k"),
        '\u03C1' to ("Greek" to "p"),
        '\u03C5' to ("Greek" to "u"),
        '\u0131' to ("Latin-Dotless" to "i"),
        '\u0261' to ("Latin-Ext" to "g"),
        '\uFF41' to ("Fullwidth" to "a"),
    )

    fun parse(rawInput: String): ParsedPayload {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return ParsedPayload(
                rawPayload = rawInput,
                redactedPayload = "",
                normalizedUrl = "",
                canonicalUrlWithoutFragment = "",
                defangedDisplay = "[empty payload]",
                payloadType = PayloadType.PLAIN_TEXT,
                scheme = "",
                host = "",
                registrableDomain = "",
                subdomain = "",
                path = "",
                query = "",
                port = null,
                userInfo = null,
                punycodeHost = "",
                unicodeHost = "",
                confusableSpans = emptyList(),
                parseError = "Empty QR payload",
            )
        }

        val lower = trimmed.lowercase(Locale.ROOT)
        val type = classifyPayload(trimmed, lower)

        if (type != PayloadType.URL && type != PayloadType.DEEP_LINK && type != PayloadType.ANDROID_INTENT && type != PayloadType.DANGEROUS_SCHEME) {
            return ParsedPayload(
                rawPayload = trimmed,
                redactedPayload = redactText(trimmed),
                normalizedUrl = trimmed,
                canonicalUrlWithoutFragment = trimmed,
                defangedDisplay = defangText(trimmed),
                payloadType = type,
                scheme = lower.substringBefore(':', ""),
                host = "",
                registrableDomain = "",
                subdomain = "",
                path = "",
                query = "",
                port = null,
                userInfo = null,
                punycodeHost = "",
                unicodeHost = "",
                confusableSpans = detectConfusables(trimmed),
            )
        }

        val scheme = lower.substringBefore(':', "")
        if (type == PayloadType.DANGEROUS_SCHEME) {
            return ParsedPayload(
                rawPayload = trimmed,
                redactedPayload = trimmed,
                normalizedUrl = trimmed,
                canonicalUrlWithoutFragment = trimmed,
                defangedDisplay = defangText(trimmed),
                payloadType = type,
                scheme = scheme,
                host = "",
                registrableDomain = "",
                subdomain = "",
                path = trimmed.substringAfter(':', ""),
                query = "",
                port = null,
                userInfo = null,
                punycodeHost = "",
                unicodeHost = "",
                confusableSpans = detectConfusables(trimmed),
            )
        }

        // N12: Extract #qrs= BEFORE stripping fragment
        val fragmentPart = if (trimmed.contains('#')) trimmed.substringAfter('#') else ""
        val (qrAuthFragment, qrAuthMalformed) = parseQrAuthFragment(fragmentPart)

        return try {
            val beforeFrag = trimmed.substringBefore('#')
            val uri = URI(beforeFrag.replace(" ", "%20"))
            val rawAuthority = uri.rawAuthority ?: ""
            val userInfo = uri.rawUserInfo
            val hostPartWithPort = rawAuthority.substringAfterLast('@', rawAuthority)
            val extractedHost = extractHostClean(uri.host ?: hostPartWithPort)
            val port = if (uri.port != -1) uri.port else null
            val rawPath = (uri.rawPath ?: "").ifEmpty { "/" }
            val rawQuery = uri.rawQuery ?: ""

            val unicodeHost = runCatching {
                if (extractedHost.contains("xn--", ignoreCase = true)) {
                    IDN.toUnicode(extractedHost)
                } else {
                    extractedHost
                }
            }.getOrDefault(extractedHost).lowercase(Locale.ROOT)

            val punycodeHost = runCatching {
                IDN.toASCII(unicodeHost)
            }.getOrDefault(extractedHost).lowercase(Locale.ROOT)

            val (registrable, subdomain) = splitDomain(unicodeHost)
            val redactedQuery = redactQuery(rawQuery)

            val canonicalUrlWithoutFragment = buildString {
                append(scheme).append("://")
                if (!userInfo.isNullOrEmpty()) append(userInfo).append("@")
                append(punycodeHost)
                if (port != null) append(":").append(port)
                append(rawPath)
                if (rawQuery.isNotEmpty()) append("?").append(rawQuery)
            }

            val normalizedUrl = buildString {
                append(scheme).append("://")
                if (!userInfo.isNullOrEmpty()) append(userInfo).append("@")
                append(punycodeHost)
                if (port != null) append(":").append(port)
                append(rawPath)
                if (redactedQuery.isNotEmpty()) append("?").append(redactedQuery)
            }

            val defanged = defangUrl(scheme, userInfo, unicodeHost, port, rawPath, redactedQuery)
            val confusables = detectConfusables(unicodeHost)

            ParsedPayload(
                rawPayload = trimmed,
                redactedPayload = redactQueryInRaw(trimmed),
                normalizedUrl = normalizedUrl,
                canonicalUrlWithoutFragment = canonicalUrlWithoutFragment,
                defangedDisplay = defanged,
                payloadType = type,
                scheme = scheme,
                host = unicodeHost,
                registrableDomain = registrable,
                subdomain = subdomain,
                path = safeDecode(rawPath),
                query = safeDecode(rawQuery),
                port = port,
                userInfo = userInfo,
                punycodeHost = punycodeHost,
                unicodeHost = unicodeHost,
                confusableSpans = confusables,
                qrAuthFragment = qrAuthFragment,
                qrAuthMalformedReason = qrAuthMalformed,
            )
        } catch (ex: Exception) {
            val afterScheme = trimmed.substringBefore('#').substringAfter("://", trimmed)
            val authority = afterScheme.substringBefore('/').substringBefore('?')
            val userInfo = if (authority.contains('@')) authority.substringBeforeLast('@') else null
            val hostOnly = authority.substringAfterLast('@').substringBefore(':').lowercase(Locale.ROOT)
            val (registrable, subdomain) = splitDomain(hostOnly)
            ParsedPayload(
                rawPayload = trimmed,
                redactedPayload = redactText(trimmed),
                normalizedUrl = trimmed,
                canonicalUrlWithoutFragment = trimmed.substringBefore('#'),
                defangedDisplay = defangText(trimmed),
                payloadType = type,
                scheme = scheme,
                host = hostOnly,
                registrableDomain = registrable,
                subdomain = subdomain,
                path = "/" + afterScheme.substringAfter('/', ""),
                query = "",
                port = null,
                userInfo = userInfo,
                punycodeHost = hostOnly,
                unicodeHost = hostOnly,
                confusableSpans = detectConfusables(hostOnly),
                qrAuthFragment = qrAuthFragment,
                qrAuthMalformedReason = qrAuthMalformed,
                parseError = ex.message ?: "Malformed URI structure",
            )
        }
    }

    /**
     * Parses `#qrs=v1.<kid>.<iat>.<exp>.<sig>` fragment parameter per N12 QR-Auth spec.
     */
    fun parseQrAuthFragment(fragment: String): Pair<QrAuthFragment?, String?> {
        if (fragment.isBlank()) return null to null
        val qrsParam = fragment.split('&')
            .firstOrNull { it.startsWith("qrs=") }
            ?.removePrefix("qrs=")
            ?: return null to null

        val parts = qrsParam.split('.')
        if (parts.size != 5) {
            return null to "Malformed #qrs signature token (expected 5 dot-separated fields)"
        }
        val (ver, kid, iatStr, expStr, sig) = parts
        if (ver != "v1" || kid.isBlank() || sig.isBlank()) {
            return null to "Unsupported or incomplete #qrs version/fields"
        }
        val iat = iatStr.toLongOrNull() ?: return null to "Invalid #qrs issued-at timestamp"
        val exp = expStr.toLongOrNull() ?: return null to "Invalid #qrs expiration timestamp"
        return QrAuthFragment(
            version = ver,
            kid = kid,
            iat = iat,
            exp = exp,
            sigB64Url = sig,
        ) to null
    }

    private fun classifyPayload(raw: String, lower: String): PayloadType {
        return when {
            lower.startsWith("javascript:") ||
                lower.startsWith("data:") ||
                lower.startsWith("vbscript:") ||
                lower.startsWith("file:") ||
                lower.startsWith("blob:") -> PayloadType.DANGEROUS_SCHEME
            lower.startsWith("intent:") -> PayloadType.ANDROID_INTENT
            lower.startsWith("http://") || lower.startsWith("https://") -> PayloadType.URL
            lower.startsWith("wifi:") -> PayloadType.WIFI
            lower.startsWith("upi://") -> PayloadType.PAYMENT_UPI
            lower.startsWith("bitcoin:") || lower.startsWith("ethereum:") || lower.startsWith("solana:") -> PayloadType.PAYMENT_CRYPTO
            lower.startsWith("smsto:") || lower.startsWith("sms:") -> PayloadType.SMS
            lower.startsWith("tel:") -> PayloadType.TEL
            lower.startsWith("mailto:") -> PayloadType.MAILTO
            lower.startsWith("geo:") -> PayloadType.GEO
            lower.startsWith("begin:vcard") || lower.startsWith("mecard:") -> PayloadType.VCARD
            raw.contains("://") && lower.substringBefore("://").all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' } -> PayloadType.DEEP_LINK
            else -> PayloadType.PLAIN_TEXT
        }
    }

    private fun extractHostClean(raw: String): String {
        val noBrackets = raw.removePrefix("[").removeSuffix("]")
        return if (noBrackets.contains(':') && !raw.startsWith("[")) {
            noBrackets.substringBefore(':')
        } else {
            noBrackets
        }.trimEnd('.').lowercase(Locale.ROOT)
    }

    fun splitDomain(host: String): Pair<String, String> {
        if (host.isEmpty()) return "" to ""
        if (host.all { it.isDigit() || it == '.' } || host.startsWith("0x", true)) {
            return host to ""
        }
        val labels = host.split('.').filter { it.isNotEmpty() }
        if (labels.size <= 1) return host to ""
        val lastTwo = "${labels[labels.size - 2]}.${labels.last()}"
        val registrableCount = if (labels.size >= 3 && lastTwo in twoLevelPublicSuffixes) 3 else 2
        val registrable = labels.takeLast(registrableCount).joinToString(".")
        val sub = labels.dropLast(registrableCount).joinToString(".")
        return registrable to sub
    }

    fun detectConfusables(input: String): List<ConfusableSpan> {
        val spans = mutableListOf<ConfusableSpan>()
        input.forEachIndexed { idx, ch ->
            val mapped = confusableMap[ch]
            if (mapped != null) {
                spans.add(
                    ConfusableSpan(
                        startIndex = idx,
                        endIndex = idx + 1,
                        char = ch.toString(),
                        codePointHex = "U+%04X".format(ch.code),
                        scriptName = mapped.first,
                        lookalikeAscii = mapped.second,
                    )
                )
            } else if (ch.code > 127 && (ch in '\u200B'..'\u200F' || ch in '\u202A'..'\u202E' || ch in '\u2066'..'\u2069')) {
                spans.add(
                    ConfusableSpan(
                        startIndex = idx,
                        endIndex = idx + 1,
                        char = "[CTRL]",
                        codePointHex = "U+%04X".format(ch.code),
                        scriptName = "Invisible/Bidi",
                        lookalikeAscii = "",
                    )
                )
            }
        }
        return spans
    }

    fun defangUrl(
        scheme: String,
        userInfo: String?,
        host: String,
        port: Int?,
        path: String,
        query: String,
    ): String {
        val safeScheme = when (scheme.lowercase(Locale.ROOT)) {
            "http" -> "hxxp"
            "https" -> "hxxps"
            else -> scheme
        }
        val safeHost = host.replace(".", "[.]")
        return buildString {
            if (safeScheme.isNotEmpty()) append(safeScheme).append("://")
            if (!userInfo.isNullOrEmpty()) append(userInfo).append("@")
            append(safeHost)
            if (port != null) append(":").append(port)
            append(path)
            if (query.isNotEmpty()) append("?").append(query)
        }
    }

    fun defangText(text: String): String {
        return text
            .replace("https://", "hxxps://", ignoreCase = true)
            .replace("http://", "hxxp://", ignoreCase = true)
            .replace("javascript:", "j4vascript:", ignoreCase = true)
            .replace(".", "[.]")
    }

    private fun redactQuery(query: String): String {
        if (query.isEmpty()) return ""
        return query.split('&').joinToString("&") { part ->
            val eqIdx = part.indexOf('=')
            if (eqIdx <= 0) {
                part
            } else {
                val key = part.substring(0, eqIdx)
                if (key.lowercase(Locale.ROOT) in sensitiveParams) {
                    "$key=[REDACTED]"
                } else {
                    part
                }
            }
        }
    }

    private fun redactQueryInRaw(raw: String): String {
        val noFrag = raw.substringBefore('#')
        val frag = if (raw.contains('#')) "#" + raw.substringAfter('#') else ""
        val qIdx = noFrag.indexOf('?')
        if (qIdx == -1) return raw
        val base = noFrag.substring(0, qIdx)
        val q = noFrag.substring(qIdx + 1)
        return "$base?${redactQuery(q)}$frag"
    }

    private fun redactText(raw: String): String =
        raw.replace(Regex("(pin|otp|password|token)=[^&;\\s]+", RegexOption.IGNORE_CASE), "$1=[REDACTED]")

    private fun safeDecode(value: String): String =
        runCatching { URLDecoder.decode(value, StandardCharsets.UTF_8.name()) }.getOrDefault(value)
}
