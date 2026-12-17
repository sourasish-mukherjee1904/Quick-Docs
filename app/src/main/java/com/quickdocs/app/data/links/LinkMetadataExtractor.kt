package com.quickdocs.app.data.links

import com.quickdocs.app.data.extraction.RepresentativeTextSelector
import com.quickdocs.app.data.local.entity.LinkMetadataLimits
import com.quickdocs.app.data.local.entity.SavedLinkContentType
import com.quickdocs.app.data.local.entity.SavedLinkMetadataStatus
import org.json.JSONObject
import org.jsoup.Jsoup
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.Locale

data class ExtractedLinkMetadata(
    val title: String,
    val extractedDescription: String?,
    val siteName: String,
    val creatorName: String?,
    val thumbnailUrl: String?,
    val contentType: SavedLinkContentType,
    val metadataStatus: SavedLinkMetadataStatus,
    val note: String? = null,
)

class LinkMetadataExtractor(
    private val httpClient: SafeHttpClient = SafeHttpClient(),
) {

    suspend fun extract(validatedUrl: ValidatedUrl): ExtractedLinkMetadata {
        if (validatedUrl.isYouTube) {
            val oembedUrl = buildYouTubeOEmbedUrl(validatedUrl.normalizedUrl)
            val oembedResult = httpClient.fetchBounded(
                url = oembedUrl,
                maxBytes = 128 * 1024,
                stopAtHeadEnd = false,
                acceptHeader = "application/json",
            )
            if (oembedResult is SafeHttpResult.Success) {
                val jsonText = oembedResult.bytes.toString(StandardCharsets.UTF_8)
                parseYouTubeOEmbedJson(jsonText, validatedUrl)?.let { parsed ->
                    return parsed
                }
            }

            // Fallback to HTML meta tags for YouTube pages if oEmbed did not return data.
            val htmlFallback = fetchAndParseHtml(validatedUrl)
            if (htmlFallback.metadataStatus != SavedLinkMetadataStatus.FAILED) {
                return htmlFallback.copy(
                    siteName = "YouTube",
                    contentType = SavedLinkContentType.YOUTUBE,
                )
            }

            return fallbackMetadata(
                validatedUrl = validatedUrl,
                contentType = SavedLinkContentType.YOUTUBE,
                note = (oembedResult as? SafeHttpResult.Failure)?.reason
                    ?: "Could not retrieve YouTube metadata; saved manually.",
            )
        }

        return fetchAndParseHtml(validatedUrl)
    }

    private suspend fun fetchAndParseHtml(validatedUrl: ValidatedUrl): ExtractedLinkMetadata {
        val httpResult = httpClient.fetchBounded(
            url = validatedUrl.originalUrl,
            maxBytes = 512 * 1024,
            stopAtHeadEnd = true,
        )
        return when (httpResult) {
            is SafeHttpResult.Failure -> fallbackMetadata(
                validatedUrl = validatedUrl,
                contentType = if (validatedUrl.isYouTube) SavedLinkContentType.YOUTUBE else SavedLinkContentType.WEBSITE,
                note = httpResult.reason,
            )
            is SafeHttpResult.Success -> {
                val ct = httpResult.contentType?.lowercase(Locale.ROOT).orEmpty()
                if (ct.isNotBlank() && !ct.contains("html") && !ct.contains("xml") && !ct.contains("text/")) {
                    return fallbackMetadata(
                        validatedUrl = validatedUrl,
                        contentType = SavedLinkContentType.WEBSITE,
                        note = "Non-HTML resource ($ct); saved with URL details.",
                    )
                }
                val charset = SafeHttpClient.extractCharset(httpResult.contentType)
                val html = String(httpResult.bytes, charset)
                parseHtmlMetadata(html, httpResult.finalUrl, validatedUrl)
            }
        }
    }

    fun parseYouTubeOEmbedJson(jsonText: String, validatedUrl: ValidatedUrl): ExtractedLinkMetadata? {
        return runCatching {
            val obj = JSONObject(jsonText)
            val rawTitle = obj.optString("title", "").trim()
            if (rawTitle.isEmpty()) return null
            val rawAuthor = obj.optString("author_name", "").trim().ifEmpty { null }
            val rawThumb = obj.optString("thumbnail_url", "").trim().ifEmpty { null }
            val safeThumb = rawThumb?.takeIf {
                UrlSecurityValidator.validateSyntaxAndHost(it) is UrlValidationResult.Valid
            }

            val cappedTitle = enforceLimit(rawTitle, LinkMetadataLimits.MAX_TITLE_CHARS)
            val cappedAuthor = rawAuthor?.let { enforceLimit(it, LinkMetadataLimits.MAX_CREATOR_CHARS) }
            val status = if (cappedAuthor != null || safeThumb != null) {
                SavedLinkMetadataStatus.SUCCESS
            } else {
                SavedLinkMetadataStatus.PARTIAL
            }

            ExtractedLinkMetadata(
                title = cappedTitle.ifBlank { validatedUrl.cleanDomain },
                extractedDescription = null,
                siteName = "YouTube",
                creatorName = cappedAuthor,
                thumbnailUrl = safeThumb,
                contentType = SavedLinkContentType.YOUTUBE,
                metadataStatus = status,
            )
        }.getOrNull()
    }

    fun parseHtmlMetadata(
        html: String,
        baseUrl: String,
        validatedUrl: ValidatedUrl,
    ): ExtractedLinkMetadata {
        val doc = Jsoup.parse(html, baseUrl)

        fun metaContent(vararg selectors: String): String? {
            for (sel in selectors) {
                val value = doc.selectFirst(sel)?.attr("content")?.trim()
                if (!value.isNullOrBlank()) return value
            }
            return null
        }

        val rawTitle = metaContent(
            "meta[property=og:title]",
            "meta[name=og:title]",
            "meta[name=twitter:title]",
            "meta[property=twitter:title]",
        ) ?: doc.title().trim().ifBlank { null }

        val rawDescription = metaContent(
            "meta[property=og:description]",
            "meta[name=og:description]",
            "meta[name=twitter:description]",
            "meta[property=twitter:description]",
            "meta[name=description]",
        )

        val rawSiteName = metaContent(
            "meta[property=og:site_name]",
            "meta[name=og:site_name]",
            "meta[name=application-name]",
        ) ?: resolveKnownPlatformName(validatedUrl.cleanDomain)

        val rawCreator = metaContent(
            "meta[name=author]",
            "meta[property=article:author]",
            "meta[name=twitter:creator]",
            "meta[property=og:article:author]",
        )?.takeIf { !it.startsWith("http://") && !it.startsWith("https://") }

        val rawImage = metaContent(
            "meta[property=og:image]",
            "meta[property=og:image:secure_url]",
            "meta[name=og:image]",
            "meta[name=twitter:image]",
            "meta[property=twitter:image]",
        )
        val resolvedThumb = rawImage?.let { SafeHttpClient.resolveRelativeUrl(baseUrl, it) }?.takeIf {
            UrlSecurityValidator.validateSyntaxAndHost(it) is UrlValidationResult.Valid
        }

        val ogType = metaContent("meta[property=og:type]")?.lowercase(Locale.ROOT)
        val hasArticleMeta = ogType == "article" ||
            doc.selectFirst("meta[property^=article:]") != null ||
            rawCreator != null

        val contentType = when {
            validatedUrl.isYouTube -> SavedLinkContentType.YOUTUBE
            hasArticleMeta -> SavedLinkContentType.ARTICLE
            else -> SavedLinkContentType.WEBSITE
        }

        val titleText = rawTitle?.let { enforceLimit(it, LinkMetadataLimits.MAX_TITLE_CHARS) }
            ?.ifBlank { null }
        val descText = rawDescription?.let { enforceLimit(it, LinkMetadataLimits.MAX_EXTRACTED_DESCRIPTION_CHARS) }
            ?.ifBlank { null }
        val siteText = enforceLimit(rawSiteName, LinkMetadataLimits.MAX_SITE_NAME_CHARS)
            .ifBlank { validatedUrl.cleanDomain }
        val creatorText = rawCreator?.let { enforceLimit(it, LinkMetadataLimits.MAX_CREATOR_CHARS) }
            ?.ifBlank { null }

        val status = when {
            titleText != null && (descText != null || creatorText != null || resolvedThumb != null) ->
                SavedLinkMetadataStatus.SUCCESS
            titleText != null || descText != null ->
                SavedLinkMetadataStatus.PARTIAL
            else ->
                SavedLinkMetadataStatus.FAILED
        }

        return ExtractedLinkMetadata(
            title = titleText ?: validatedUrl.cleanDomain,
            extractedDescription = descText,
            siteName = siteText,
            creatorName = creatorText,
            thumbnailUrl = resolvedThumb,
            contentType = contentType,
            metadataStatus = status,
        )
    }

    fun fallbackMetadata(
        validatedUrl: ValidatedUrl,
        contentType: SavedLinkContentType = if (validatedUrl.isYouTube) SavedLinkContentType.YOUTUBE else SavedLinkContentType.WEBSITE,
        note: String? = null,
    ): ExtractedLinkMetadata {
        val siteName = if (validatedUrl.isYouTube) {
            "YouTube"
        } else {
            resolveKnownPlatformName(validatedUrl.cleanDomain)
        }
        return ExtractedLinkMetadata(
            title = enforceLimit(validatedUrl.cleanDomain, LinkMetadataLimits.MAX_TITLE_CHARS),
            extractedDescription = null,
            siteName = enforceLimit(siteName, LinkMetadataLimits.MAX_SITE_NAME_CHARS),
            creatorName = null,
            thumbnailUrl = null,
            contentType = contentType,
            metadataStatus = SavedLinkMetadataStatus.FAILED,
            note = note,
        )
    }

    companion object {
        fun buildYouTubeOEmbedUrl(watchUrl: String): String {
            val encoded = URLEncoder.encode(watchUrl, StandardCharsets.UTF_8.name())
            return "https://www.youtube.com/oembed?url=$encoded&format=json"
        }

        fun enforceLimit(raw: String, maxChars: Int): String {
            val normalized = raw.replace(Regex("\\s+"), " ").trim()
            if (normalized.isEmpty()) return ""
            return RepresentativeTextSelector.truncateUnicodeSafe(normalized, maxChars)
        }

        fun resolveKnownPlatformName(cleanDomain: String): String {
            val lower = cleanDomain.lowercase(Locale.ROOT)
            return when {
                lower == "youtube.com" || lower == "youtu.be" -> "YouTube"
                lower == "github.com" || lower.endsWith(".github.io") -> "GitHub"
                lower == "medium.com" || lower.endsWith(".medium.com") -> "Medium"
                lower.endsWith("geeksforgeeks.org") -> "GeeksforGeeks"
                lower.endsWith("wikipedia.org") -> "Wikipedia"
                lower.endsWith("stackoverflow.com") -> "Stack Overflow"
                lower == "developer.android.com" -> "Android Developers"
                lower == "arxiv.org" -> "arXiv"
                else -> cleanDomain
            }
        }
    }
}
