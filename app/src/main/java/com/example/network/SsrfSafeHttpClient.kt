package com.example.network

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.util.Locale
import javax.net.SocketFactory
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

class SsrfBlockedException(message: String) : SecurityException(message)

fun interface DnsResolver {
    fun resolveAll(host: String): List<InetAddress>
}

data class HttpFetchConfig(
    val timeoutMs: Int = 3000,
    val maxRedirects: Int = 5,
    val maxBodyBytes: Int = 256 * 1024,
    val httpsOnly: Boolean = false,
    val productionMode: Boolean = true,
    val fixtureHosts: Set<String> = emptySet(),
    val dnsResolver: DnsResolver = DnsResolver { host -> InetAddress.getAllByName(host).toList() },
    val testPortOverride: Int? = null,
)

data class SafeHttpResponse(
    val finalUrl: String,
    val statusCode: Int,
    val bodyText: String,
    val redirectChain: List<String>,
    val tlsCertSha256: String?,
)

/**
 * SSRF-hardened HTTP(S) fetcher implementing single-resolve DNS validation and pinned-IP sockets
 * so DNS rebinding is impossible between validation and connect.
 */
object SsrfSafeHttpClient {

    fun fetch(url: String, config: HttpFetchConfig = HttpFetchConfig()): SafeHttpResponse {
        if (config.productionMode && (config.fixtureHosts.isNotEmpty() || config.testPortOverride != null)) {
            throw SsrfBlockedException("FIXTURE_HOSTS is rejected in production mode")
        }

        val redirects = mutableListOf(url)
        var currentUrl = url
        var lastTlsFingerprint: String? = null

        for (hop in 0..config.maxRedirects) {
            val uri = runCatching { URI(currentUrl) }.getOrElse {
                throw SsrfBlockedException("Invalid URI syntax: ${it.message}")
            }
            val scheme = (uri.scheme ?: "").lowercase(Locale.ROOT)
            if (config.httpsOnly && scheme != "https") {
                throw SsrfBlockedException("HTTPS required, got '$scheme'")
            }
            if (scheme != "http" && scheme != "https") {
                throw SsrfBlockedException("Blocked URI scheme '$scheme'")
            }

            val host = (uri.host ?: "").lowercase(Locale.ROOT)
            if (host.isBlank()) {
                throw SsrfBlockedException("Missing host in URI")
            }

            val isFixtureAllowed = !config.productionMode && host in config.fixtureHosts
            val validatedIp = if (isFixtureAllowed) {
                config.dnsResolver.resolveAll(host).firstOrNull()
                    ?: throw SsrfBlockedException("Unable to resolve fixture host '$host'")
            } else {
                resolveAndValidateAll(host, config.dnsResolver)
            }

            val port = if (isFixtureAllowed && config.testPortOverride != null) {
                config.testPortOverride
            } else if (uri.port != -1) {
                uri.port
            } else if (scheme == "https") {
                443
            } else {
                80
            }
            val pathAndQuery = buildString {
                append((uri.rawPath ?: "").ifEmpty { "/" })
                if (!uri.rawQuery.isNullOrEmpty()) append("?").append(uri.rawQuery)
            }

            val connResult = executePinnedRequest(
                scheme = scheme,
                originalHost = host,
                pinnedIp = validatedIp,
                port = port,
                pathAndQuery = pathAndQuery,
                timeoutMs = config.timeoutMs,
                maxBodyBytes = config.maxBodyBytes,
            )
            lastTlsFingerprint = connResult.tlsCertSha256 ?: lastTlsFingerprint

            if (connResult.statusCode in 300..399 && !connResult.locationHeader.isNullOrBlank()) {
                if (hop == config.maxRedirects) {
                    throw SsrfBlockedException("Redirect hop limit (${config.maxRedirects}) exceeded")
                }
                val nextUri = uri.resolve(connResult.locationHeader).toString()
                redirects.add(nextUri)
                currentUrl = nextUri
                continue
            }

            return SafeHttpResponse(
                finalUrl = currentUrl,
                statusCode = connResult.statusCode,
                bodyText = connResult.body,
                redirectChain = redirects,
                tlsCertSha256 = lastTlsFingerprint,
            )
        }

        throw SsrfBlockedException("Redirect loop exceeded")
    }

    /**
     * Resolves host once and checks EVERY returned A/AAAA record. Returns the first validated IP
     * to pin the socket connection.
     */
    fun resolveAndValidateAll(host: String, resolver: DnsResolver = DnsResolver { InetAddress.getAllByName(it).toList() }): InetAddress {
        val cleanHost = host.trim().removePrefix("[").removeSuffix("]").lowercase(Locale.ROOT)
        if (cleanHost == "localhost" || cleanHost.endsWith(".localhost") || cleanHost.endsWith(".internal") || cleanHost.endsWith(".local")) {
            throw SsrfBlockedException("Blocked internal hostname '$cleanHost'")
        }
        if (isObfuscatedNumericIpv4(cleanHost)) {
            val parsed = parseObfuscatedIpv4(cleanHost)
            if (parsed == null || !isPublicInetAddress(parsed)) {
                throw SsrfBlockedException("Blocked numeric/obfuscated IP literal '$cleanHost'")
            }
        }

        val addresses = runCatching { resolver.resolveAll(cleanHost) }.getOrElse {
            throw SsrfBlockedException("DNS resolution failed for '$cleanHost': ${it.message}")
        }
        if (addresses.isEmpty()) {
            throw SsrfBlockedException("No DNS records for '$cleanHost'")
        }
        for (addr in addresses) {
            if (!isPublicInetAddress(addr)) {
                throw SsrfBlockedException("SSRF blocked non-public IP ${addr.hostAddress} for '$cleanHost'")
            }
        }
        return addresses.first()
    }

    fun isPublicInetAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return false
        }

        val bytes = address.address
        if (address is Inet4Address || bytes.size == 4) {
            return isPublicIpv4Bytes(bytes)
        }

        if (address is Inet6Address || bytes.size == 16) {
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            // Unique Local Address fc00::/7
            if ((b0 and 0xFE) == 0xFC) return false
            // Link-local fe80::/10
            if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return false
            // Multicast ff00::/8
            if (b0 == 0xFF) return false
            // Documentation 2001:db8::/32
            if (b0 == 0x20 && b1 == 0x01 && (bytes[2].toInt() and 0xFF) == 0x0D && (bytes[3].toInt() and 0xFF) == 0xB8) return false
            // Teredo 2001:0000::/32
            if (b0 == 0x20 && b1 == 0x01 && bytes[2].toInt() == 0 && bytes[3].toInt() == 0) return false
            // 6to4 2002::/16 (embedded IPv4 at bytes 2..5)
            if (b0 == 0x20 && b1 == 0x02) {
                val embedded = bytes.copyOfRange(2, 6)
                return isPublicIpv4Bytes(embedded)
            }
            // IPv4-mapped ::ffff:a.b.c.d
            val isV4Mapped = (0..9).all { bytes[it].toInt() == 0 } &&
                (bytes[10].toInt() and 0xFF) == 0xFF &&
                (bytes[11].toInt() and 0xFF) == 0xFF
            if (isV4Mapped) {
                return isPublicIpv4Bytes(bytes.copyOfRange(12, 16))
            }
            // IPv4-compatible ::a.b.c.d
            val isV4Compat = (0..11).all { bytes[it].toInt() == 0 }
            if (isV4Compat) {
                return isPublicIpv4Bytes(bytes.copyOfRange(12, 16))
            }
            // NAT64 64:ff9b::/96
            val isNat64 = b0 == 0x00 && b1 == 0x64 &&
                (bytes[2].toInt() and 0xFF) == 0xFF && (bytes[3].toInt() and 0xFF) == 0x9B &&
                (4..11).all { bytes[it].toInt() == 0 }
            if (isNat64) {
                return isPublicIpv4Bytes(bytes.copyOfRange(12, 16))
            }
            return true
        }
        return false
    }

    private fun isPublicIpv4Bytes(bytes: ByteArray): Boolean {
        if (bytes.size != 4) return false
        val a = bytes[0].toInt() and 0xFF
        val b = bytes[1].toInt() and 0xFF
        val c = bytes[2].toInt() and 0xFF
        return when {
            a == 0 -> false // 0.0.0.0/8
            a == 10 -> false // 10.0.0.0/8
            a == 127 -> false // 127.0.0.0/8 loopback
            a == 169 && b == 254 -> false // 169.254.0.0/16 link-local & cloud metadata
            a == 172 && b in 16..31 -> false // 172.16.0.0/12
            a == 192 && b == 168 -> false // 192.168.0.0/16
            a == 100 && b in 64..127 -> false // 100.64.0.0/10 CGNAT
            a == 192 && b == 0 && c == 0 -> false // 192.0.0.0/24 IETF protocol
            a == 192 && b == 0 && c == 2 -> false // 192.0.2.0/24 TEST-NET-1
            a == 198 && b in 18..19 -> false // 198.18.0.0/15 benchmark
            a == 198 && b == 51 && c == 100 -> false // 198.51.100.0/24 TEST-NET-2
            a == 203 && b == 0 && c == 113 -> false // 203.0.113.0/24 TEST-NET-3
            a >= 224 -> false // 224.0.0.0/4 multicast & 240/4 reserved
            else -> true
        }
    }

    private fun isObfuscatedNumericIpv4(host: String): Boolean {
        if (Regex("^\\d+$").matches(host)) return true // single decimal integer IP
        if (Regex("^0x[0-9a-f]+$", RegexOption.IGNORE_CASE).matches(host)) return true
        val parts = host.split('.')
        if (parts.size in 2..4 && parts.all { p ->
                p.startsWith("0x", true) || (p.startsWith("0") && p.length > 1 && p.all { it in '0'..'7' }) || p.all { it.isDigit() }
            }
        ) {
            return parts.any { it.startsWith("0x", true) || (it.startsWith("0") && it.length > 1) } || parts.size != 4
        }
        return false
    }

    private fun parseObfuscatedIpv4(host: String): InetAddress? = runCatching {
        val parts = host.split('.')
        val bytes = when (parts.size) {
            1 -> {
                val v = decodeNum(parts[0]) ?: return null
                byteArrayOf(((v ushr 24) and 0xFF).toByte(), ((v ushr 16) and 0xFF).toByte(), ((v ushr 8) and 0xFF).toByte(), (v and 0xFF).toByte())
            }
            4 -> {
                val nums = parts.map { decodeNum(it) ?: return null }
                if (nums.any { it < 0 || it > 255 }) return null
                byteArrayOf(nums[0].toByte(), nums[1].toByte(), nums[2].toByte(), nums[3].toByte())
            }
            else -> return null
        }
        InetAddress.getByAddress(bytes)
    }.getOrNull()

    private fun decodeNum(token: String): Long? = when {
        token.startsWith("0x", true) -> token.drop(2).toLongOrNull(16)
        token.startsWith("0") && token.length > 1 -> token.drop(1).toLongOrNull(8)
        else -> token.toLongOrNull(10)
    }

    private data class PinnedResponse(
        val statusCode: Int,
        val body: String,
        val locationHeader: String?,
        val tlsCertSha256: String?,
    )

    private fun executePinnedRequest(
        scheme: String,
        originalHost: String,
        pinnedIp: InetAddress,
        port: Int,
        pathAndQuery: String,
        timeoutMs: Int,
        maxBodyBytes: Int,
    ): PinnedResponse {
        val rawSocket = Socket()
        rawSocket.connect(InetSocketAddress(pinnedIp, port), timeoutMs)
        rawSocket.soTimeout = timeoutMs

        var certSha: String? = null
        val activeSocket: Socket = if (scheme == "https") {
            val baseFactory = SSLSocketFactory.getDefault() as SSLSocketFactory
            val ssl = baseFactory.createSocket(rawSocket, originalHost, port, true) as SSLSocket
            val params = SSLParameters().apply {
                serverNames = listOf(SNIHostName(originalHost))
                endpointIdentificationAlgorithm = "HTTPS"
            }
            ssl.sslParameters = params
            ssl.startHandshake()
            val peerCert = ssl.session.peerCertificates.firstOrNull() as? X509Certificate
            if (peerCert != null) {
                certSha = MessageDigest.getInstance("SHA-256")
                    .digest(peerCert.encoded)
                    .joinToString("") { "%02x".format(it) }
            }
            ssl
        } else {
            rawSocket
        }

        activeSocket.use { sock ->
            val out = sock.getOutputStream()
            val req = buildString {
                append("GET ").append(pathAndQuery).append(" HTTP/1.1\r\n")
                append("Host: ").append(originalHost)
                if ((scheme == "http" && port != 80) || (scheme == "https" && port != 443)) {
                    append(":").append(port)
                }
                append("\r\n")
                append("User-Agent: QRShield-Android/2.5\r\n")
                append("Accept: text/html,application/json;q=0.9,*/*;q=0.8\r\n")
                append("Connection: close\r\n\r\n")
            }
            out.write(req.toByteArray(Charsets.UTF_8))
            out.flush()

            val rawBytes = readBounded(sock.getInputStream(), maxBodyBytes + 16 * 1024)
            val rawText = rawBytes.toString(Charsets.UTF_8)
            val headerEnd = rawText.indexOf("\r\n\r\n")
            if (headerEnd < 0) throw IOException("Malformed HTTP response")

            val headerBlock = rawText.substring(0, headerEnd)
            val bodyPart = rawText.substring(headerEnd + 4).take(maxBodyBytes)
            val headerLines = headerBlock.split("\r\n")
            val statusCode = headerLines.firstOrNull()
                ?.split(' ')
                ?.getOrNull(1)
                ?.toIntOrNull()
                ?: throw IOException("Invalid HTTP status line")

            val location = headerLines.drop(1)
                .firstOrNull { it.startsWith("location:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.trim()

            return PinnedResponse(
                statusCode = statusCode,
                body = bodyPart,
                locationHeader = location,
                tlsCertSha256 = certSha,
            )
        }
    }

    private fun readBounded(stream: InputStream, maxBytes: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        var total = 0
        while (total < maxBytes) {
            val read = stream.read(buf, 0, minOf(buf.size, maxBytes - total))
            if (read == -1) break
            baos.write(buf, 0, read)
            total += read
        }
        return baos.toByteArray()
    }
}
