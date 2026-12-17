package com.quickdocs.app.data.links

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets

sealed interface SafeHttpResult {
    data class Success(
        val finalUrl: String,
        val statusCode: Int,
        val contentType: String?,
        val bytes: ByteArray,
    ) : SafeHttpResult

    data class Failure(
        val reason: String,
        val statusCode: Int? = null,
    ) : SafeHttpResult
}

/**
 * Hardened HTTP/HTTPS fetcher for link metadata and thumbnails:
 * - No cookies, auth headers, or browser state
 * - Manual redirect validation against SSRF & redirect loops
 * - Strict connect/read timeouts and response byte limits
 */
class SafeHttpClient(
    private val dnsResolver: DnsResolver = DnsResolver { java.net.InetAddress.getAllByName(it) },
    private val connectTimeoutMs: Int = 8_000,
    private val readTimeoutMs: Int = 8_000,
    private val maxRedirects: Int = 5,
) {

    suspend fun fetchBounded(
        url: String,
        maxBytes: Int = 512 * 1024,
        stopAtHeadEnd: Boolean = false,
        acceptHeader: String = "text/html,application/xhtml+xml,application/json;q=0.9,*/*;q=0.8",
    ): SafeHttpResult = withContext(Dispatchers.IO) {
        var currentUrl = url
        val visited = linkedSetOf<String>()

        for (hop in 0..maxRedirects) {
            if (!visited.add(currentUrl)) {
                return@withContext SafeHttpResult.Failure("Redirect loop blocked.")
            }

            val validation = UrlSecurityValidator.validateSyntaxAndHost(currentUrl)
            if (validation !is UrlValidationResult.Valid) {
                val err = (validation as UrlValidationResult.Invalid).reason
                return@withContext SafeHttpResult.Failure(err)
            }

            val dnsCheck = UrlSecurityValidator.resolveAndVerifyPublicAddress(
                host = validation.url.host,
                dnsResolver = dnsResolver,
            )
            if (dnsCheck.isFailure) {
                return@withContext SafeHttpResult.Failure(
                    dnsCheck.exceptionOrNull()?.message ?: "Unable to verify destination host.",
                )
            }

            var connection: HttpURLConnection? = null
            try {
                connection = (URL(currentUrl).openConnection() as? HttpURLConnection)
                    ?: return@withContext SafeHttpResult.Failure("Unsupported connection type.")
                connection.instanceFollowRedirects = false
                connection.connectTimeout = connectTimeoutMs
                connection.readTimeout = readTimeoutMs
                connection.useCaches = false
                connection.requestMethod = "GET"
                connection.setRequestProperty("User-Agent", USER_AGENT)
                connection.setRequestProperty("Accept", acceptHeader)
                connection.setRequestProperty("Accept-Language", "en-US,en;q=0.9")

                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")?.trim()
                    if (location.isNullOrEmpty()) {
                        return@withContext SafeHttpResult.Failure("Invalid redirect response ($code).", code)
                    }
                    val resolved = resolveRelativeUrl(currentUrl, location)
                        ?: return@withContext SafeHttpResult.Failure("Malformed redirect URL.")
                    currentUrl = resolved
                    continue
                }

                if (code !in 200..299) {
                    return@withContext SafeHttpResult.Failure("HTTP $code returned by server.", code)
                }

                val declaredLength = connection.contentLengthLong
                if (declaredLength > maxBytes && !stopAtHeadEnd) {
                    return@withContext SafeHttpResult.Failure(
                        "Response exceeds maximum allowed size (${maxBytes / 1024} KB).",
                        code,
                    )
                }

                val contentType = connection.contentType
                val bytes = connection.inputStream.use { input ->
                    readBounded(input, maxBytes = maxBytes, stopAtHeadEnd = stopAtHeadEnd)
                }

                return@withContext SafeHttpResult.Success(
                    finalUrl = currentUrl,
                    statusCode = code,
                    contentType = contentType,
                    bytes = bytes,
                )
            } catch (e: IOException) {
                return@withContext SafeHttpResult.Failure(e.message ?: "Network error while contacting site.")
            } catch (e: Exception) {
                return@withContext SafeHttpResult.Failure(e.message ?: "Failed to fetch metadata.")
            } finally {
                connection?.disconnect()
            }
        }

        SafeHttpResult.Failure("Too many redirects.")
    }

    private fun readBounded(
        input: InputStream,
        maxBytes: Int,
        stopAtHeadEnd: Boolean,
    ): ByteArray {
        val output = ByteArrayOutputStream(minOf(maxBytes, 32 * 1024))
        val buffer = ByteArray(8192)
        var total = 0

        while (total < maxBytes) {
            val remaining = maxBytes - total
            val read = input.read(buffer, 0, minOf(buffer.size, remaining))
            if (read <= 0) break
            output.write(buffer, 0, read)
            total += read

            if (stopAtHeadEnd && total >= 1024) {
                val tailCheck = output.toString(StandardCharsets.ISO_8859_1.name())
                val tailWindow = if (tailCheck.length > 10_000) {
                    tailCheck.substring(tailCheck.length - 10_000)
                } else {
                    tailCheck
                }
                if (tailWindow.contains("</head>", ignoreCase = true)) {
                    break
                }
            }
        }
        return output.toByteArray()
    }

    companion object {
        private const val USER_AGENT = "QuickDocsAndroid/1.0 (+offline-document-manager)"

        fun resolveRelativeUrl(baseUrl: String, relativeOrAbsolute: String): String? {
            return runCatching {
                URI(baseUrl).resolve(relativeOrAbsolute).toString()
            }.getOrNull()
        }

        fun extractCharset(contentType: String?): Charset {
            if (contentType.isNullOrBlank()) return StandardCharsets.UTF_8
            val match = Regex("charset=([A-Za-z0-9._-]+)", RegexOption.IGNORE_CASE).find(contentType)
            val charsetName = match?.groupValues?.getOrNull(1) ?: return StandardCharsets.UTF_8
            return runCatching { Charset.forName(charsetName) }.getOrDefault(StandardCharsets.UTF_8)
        }
    }
}
