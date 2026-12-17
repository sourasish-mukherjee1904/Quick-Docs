package com.quickdocs.app.data.links

import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

fun interface DnsResolver {
    fun resolveAll(host: String): Array<InetAddress>
}

data class ValidatedUrl(
    val originalUrl: String,
    val normalizedUrl: String,
    val host: String,
    val cleanDomain: String,
    val isYouTube: Boolean,
    val youTubeVideoId: String?,
)

sealed interface UrlValidationResult {
    data class Valid(val url: ValidatedUrl) : UrlValidationResult
    data class Invalid(val reason: String) : UrlValidationResult
}

object UrlSecurityValidator {

    private val explicitSchemeRegex = Regex("^([a-zA-Z][a-zA-Z0-9+.-]*):(.*)$")
    private val httpUrlExtractRegex = Regex("(https?://[^\\s<>\"']+)", RegexOption.IGNORE_CASE)
    private val youTubeIdRegex = Regex("^[A-Za-z0-9_-]{6,20}$")

    private val trackingParamPrefixes = listOf("utm_")
    private val trackingParamNames = setOf(
        "fbclid",
        "gclid",
        "dclid",
        "msclkid",
        "mc_cid",
        "mc_eid",
        "_hsenc",
        "_hsmi",
        "igshid",
        "si",
        "feature",
        "pp",
        "ref_src",
    )

    fun extractFirstHttpUrl(rawText: String): String? {
        val match = httpUrlExtractRegex.find(rawText.trim()) ?: return null
        return match.value.trimEnd('.', ',', ';', ')', ']', '"', '\'')
    }

    fun validateSyntaxAndHost(rawInput: String): UrlValidationResult {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            return UrlValidationResult.Invalid("Please enter a URL.")
        }

        val extracted = extractFirstHttpUrl(trimmed)
        val candidate = if (extracted != null) {
            extracted
        } else {
            val schemeMatch = explicitSchemeRegex.matchEntire(trimmed)
            if (schemeMatch != null) {
                val scheme = schemeMatch.groupValues[1].lowercase(Locale.ROOT)
                if (scheme != "http" && scheme != "https") {
                    return UrlValidationResult.Invalid("Only http and https URLs are supported ($scheme: is not allowed).")
                }
                trimmed
            } else {
                if (trimmed.contains(Regex("\\s")) || !trimmed.contains('.')) {
                    return UrlValidationResult.Invalid("Enter a valid website or YouTube URL (e.g., https://example.com).")
                }
                "https://$trimmed"
            }
        }

        val uri = try {
            URI(candidate)
        } catch (_: Exception) {
            return UrlValidationResult.Invalid("Invalid URL syntax.")
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") {
            return UrlValidationResult.Invalid("Only http and https URLs are supported.")
        }

        if (!uri.rawUserInfo.isNullOrEmpty()) {
            return UrlValidationResult.Invalid("URLs with embedded credentials are not allowed.")
        }

        val host = uri.host?.lowercase(Locale.ROOT)?.trimEnd('.')
        if (host.isNullOrBlank()) {
            return UrlValidationResult.Invalid("URL must include a valid domain name.")
        }

        if (isBlockedHostLiteral(host)) {
            return UrlValidationResult.Invalid("Local or private network addresses are not allowed.")
        }

        if (uri.port != -1 && uri.port != 80 && uri.port != 443 && (uri.port < 1 || uri.port > 65535)) {
            return UrlValidationResult.Invalid("Invalid URL port.")
        }

        val youTubeId = extractYouTubeVideoId(uri, host)
        val normalizedUrl = normalizeUri(uri, host, youTubeId)
        val cleanDomain = host.removePrefix("www.").removePrefix("m.")

        return UrlValidationResult.Valid(
            ValidatedUrl(
                originalUrl = candidate,
                normalizedUrl = normalizedUrl,
                host = host,
                cleanDomain = cleanDomain,
                isYouTube = isYouTubeHost(host),
                youTubeVideoId = youTubeId,
            ),
        )
    }

    fun resolveAndVerifyPublicAddress(
        host: String,
        dnsResolver: DnsResolver = DnsResolver { InetAddress.getAllByName(it) },
    ): Result<Array<InetAddress>> {
        if (isBlockedHostLiteral(host)) {
            return Result.failure(SecurityException("Blocked local or private host: $host"))
        }
        val addresses = try {
            dnsResolver.resolveAll(host)
        } catch (e: Exception) {
            return Result.failure(e)
        }
        if (addresses.isEmpty()) {
            return Result.failure(SecurityException("Host could not be resolved: $host"))
        }
        for (addr in addresses) {
            if (!isPublicInternetAddress(addr)) {
                return Result.failure(SecurityException("Blocked non-public destination IP for $host"))
            }
        }
        return Result.success(addresses)
    }

    fun isPublicInternetAddress(address: InetAddress): Boolean {
        if (address.isAnyLocalAddress ||
            address.isLoopbackAddress ||
            address.isLinkLocalAddress ||
            address.isSiteLocalAddress ||
            address.isMulticastAddress
        ) {
            return false
        }

        val bytes = address.address
        return when (address) {
            is Inet4Address -> isPublicIpv4Bytes(bytes)
            is Inet6Address -> isPublicIpv6Bytes(bytes)
            else -> false
        }
    }

    private fun isPublicIpv4Bytes(bytes: ByteArray): Boolean {
        if (bytes.size != 4) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF

        if (b0 == 0) return false // 0.0.0.0/8 current network
        if (b0 == 10) return false // 10.0.0.0/8 private
        if (b0 == 100 && b1 in 64..127) return false // 100.64.0.0/10 CGNAT
        if (b0 == 127) return false // 127.0.0.0/8 loopback
        if (b0 == 169 && b1 == 254) return false // 169.254.0.0/16 link-local / cloud metadata
        if (b0 == 172 && b1 in 16..31) return false // 172.16.0.0/12 private
        if (b0 == 192 && b1 == 0 && b2 == 0) return false // 192.0.0.0/24 IETF protocol
        if (b0 == 192 && b1 == 168) return false // 192.168.0.0/16 private
        if (b0 == 198 && (b1 == 18 || b1 == 19)) return false // 198.18.0.0/15 benchmarking
        if (b0 >= 224) return false // Multicast & reserved
        return true
    }

    private fun isPublicIpv6Bytes(bytes: ByteArray): Boolean {
        if (bytes.size != 16) return false
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF

        // Unique local address fc00::/7
        if ((b0 and 0xFE) == 0xFC) return false
        // Link-local fe80::/10
        if (b0 == 0xFE && (b1 and 0xC0) == 0x80) return false
        // Documentation 2001:db8::/32
        if (b0 == 0x20 && b1 == 0x01 && (bytes[2].toInt() and 0xFF) == 0x0D && (bytes[3].toInt() and 0xFF) == 0xB8) {
            return false
        }
        // IPv4-mapped ::ffff:0:0/96
        val isIpv4Mapped = (0..9).all { bytes[it].toInt() == 0 } &&
            (bytes[10].toInt() and 0xFF) == 0xFF &&
            (bytes[11].toInt() and 0xFF) == 0xFF
        if (isIpv4Mapped) {
            return isPublicIpv4Bytes(bytes.copyOfRange(12, 16))
        }
        return true
    }

    private fun isBlockedHostLiteral(rawHost: String): Boolean {
        val host = rawHost.trim().trimStart('[').trimEnd(']').lowercase(Locale.ROOT)
        if (host.isEmpty()) return true
        if (host == "localhost" ||
            host.endsWith(".localhost") ||
            host.endsWith(".local") ||
            host.endsWith(".internal") ||
            host.endsWith(".arpa")
        ) {
            return true
        }
        // Check pure IP literals directly offline without relying on DNS.
        val ipv4Match = Regex("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$").matchEntire(host)
        if (ipv4Match != null) {
            val octets = ipv4Match.groupValues.drop(1).mapNotNull { it.toIntOrNull() }
            if (octets.size != 4 || octets.any { it !in 0..255 }) return true
            val bytes = ByteArray(4) { octets[it].toByte() }
            return !isPublicIpv4Bytes(bytes)
        }
        if (host.contains(':')) {
            val addr = runCatching { InetAddress.getByName(host) }.getOrNull() ?: return true
            return !isPublicInternetAddress(addr)
        }
        // Single-integer / hex / octal IP obfuscation forms (e.g. 2130706433, 0x7f000001)
        if (Regex("^(0x[0-9a-f]+|\\d+|0[0-7]+)$", RegexOption.IGNORE_CASE).matches(host)) {
            return true
        }
        return false
    }

    fun isYouTubeHost(host: String): Boolean {
        val clean = host.lowercase(Locale.ROOT).removePrefix("www.").removePrefix("m.").removePrefix("music.")
        return clean == "youtube.com" || clean == "youtu.be" || clean == "youtube-nocookie.com"
    }

    fun extractYouTubeVideoId(uri: URI, host: String): String? {
        if (!isYouTubeHost(host)) return null
        val cleanHost = host.lowercase(Locale.ROOT).removePrefix("www.").removePrefix("m.").removePrefix("music.")
        val segments = uri.path.orEmpty().split('/').filter { it.isNotBlank() }

        if (cleanHost == "youtu.be") {
            val id = segments.firstOrNull()
            return id?.takeIf { youTubeIdRegex.matches(it) }
        }

        val params = parseQueryParams(uri.rawQuery)
        if (segments.firstOrNull() == "watch" || segments.isEmpty()) {
            val v = params.firstOrNull { it.first == "v" }?.second
            if (v != null && youTubeIdRegex.matches(v)) return v
        }

        val prefix = segments.firstOrNull()
        if (prefix in setOf("shorts", "live", "embed", "v")) {
            val id = segments.getOrNull(1)
            if (id != null && youTubeIdRegex.matches(id)) return id
        }
        return null
    }

    private fun normalizeUri(uri: URI, host: String, youTubeVideoId: String?): String {
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: "https"
        val cleanParams = parseQueryParams(uri.rawQuery).filterNot { (key, _) ->
            val lowerKey = key.lowercase(Locale.ROOT)
            lowerKey in trackingParamNames || trackingParamPrefixes.any { lowerKey.startsWith(it) }
        }

        if (youTubeVideoId != null) {
            val listId = cleanParams.firstOrNull { it.first == "list" }?.second
            val base = "https://www.youtube.com/watch?v=${urlEncode(youTubeVideoId)}"
            return if (!listId.isNullOrBlank()) "$base&list=${urlEncode(listId)}" else base
        }

        val portPart = when {
            uri.port == -1 -> ""
            scheme == "http" && uri.port == 80 -> ""
            scheme == "https" && uri.port == 443 -> ""
            else -> ":${uri.port}"
        }

        val rawPath = uri.rawPath.orEmpty()
        val normalizedPath = when {
            rawPath.isEmpty() || rawPath == "/" -> "/"
            rawPath.endsWith("/") -> rawPath.trimEnd('/')
            else -> rawPath
        }

        val queryPart = if (cleanParams.isEmpty()) {
            ""
        } else {
            "?" + cleanParams.joinToString("&") { (k, v) ->
                if (v == null) urlEncode(k) else "${urlEncode(k)}=${urlEncode(v)}"
            }
        }

        return "$scheme://$host$portPart$normalizedPath$queryPart"
    }

    private fun parseQueryParams(rawQuery: String?): List<Pair<String, String?>> {
        if (rawQuery.isNullOrBlank()) return emptyList()
        return rawQuery.split('&').mapNotNull { part ->
            if (part.isBlank()) return@mapNotNull null
            val idx = part.indexOf('=')
            if (idx < 0) {
                urlDecode(part) to null
            } else {
                urlDecode(part.substring(0, idx)) to urlDecode(part.substring(idx + 1))
            }
        }
    }

    private fun urlDecode(value: String): String =
        runCatching { URLDecoder.decode(value, StandardCharsets.UTF_8.name()) }.getOrDefault(value)

    private fun urlEncode(value: String): String =
        runCatching { URLEncoder.encode(value, StandardCharsets.UTF_8.name()) }.getOrDefault(value)
}
