package com.quickdocs.app

import com.quickdocs.app.data.ai.FtsIndexManager
import com.quickdocs.app.data.ai.SavedLinkTextBuilder
import com.quickdocs.app.data.links.DnsResolver
import com.quickdocs.app.data.links.LinkMetadataExtractor
import com.quickdocs.app.data.links.UrlSecurityValidator
import com.quickdocs.app.data.links.UrlValidationResult
import com.quickdocs.app.data.local.entity.LinkMetadataLimits
import com.quickdocs.app.data.local.entity.SavedLinkContentType
import com.quickdocs.app.data.local.entity.SavedLinkEntity
import com.quickdocs.app.data.local.entity.SavedLinkMetadataStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetAddress

class SavedLinksTests {

    @Test
    fun urlValidationAcceptsPublicHttpAndExtractsFromShareText() {
        val shared = "Check out this tutorial: https://www.youtube.com/watch?v=abc123XYZ&si=track99!"
        val res = UrlSecurityValidator.validateSyntaxAndHost(shared)
        assertTrue(res is UrlValidationResult.Valid)
        val valid = (res as UrlValidationResult.Valid).url
        assertTrue(valid.isYouTube)
        assertEquals("abc123XYZ", valid.youTubeVideoId)
        assertEquals("https://www.youtube.com/watch?v=abc123XYZ", valid.normalizedUrl)
    }

    @Test
    fun urlValidationNormalizesYouTubeVariantsConsistentlyWithoutMergingDifferentVideos() {
        val watch = (UrlSecurityValidator.validateSyntaxAndHost("https://www.youtube.com/watch?v=dpVid_01&utm_source=x") as UrlValidationResult.Valid).url
        val short = (UrlSecurityValidator.validateSyntaxAndHost("https://youtu.be/dpVid_01?si=foo") as UrlValidationResult.Valid).url
        val shorts = (UrlSecurityValidator.validateSyntaxAndHost("https://youtube.com/shorts/dpVid_01") as UrlValidationResult.Valid).url
        val other = (UrlSecurityValidator.validateSyntaxAndHost("https://www.youtube.com/watch?v=other999") as UrlValidationResult.Valid).url

        assertEquals(watch.normalizedUrl, short.normalizedUrl)
        assertEquals(watch.normalizedUrl, shorts.normalizedUrl)
        assertNotEquals(watch.normalizedUrl, other.normalizedUrl)
    }

    @Test
    fun urlValidationRejectsEmptyInvalidAndUnsafeSchemes() {
        assertTrue(UrlSecurityValidator.validateSyntaxAndHost("") is UrlValidationResult.Invalid)
        assertTrue(UrlSecurityValidator.validateSyntaxAndHost("   ") is UrlValidationResult.Invalid)
        assertTrue(UrlSecurityValidator.validateSyntaxAndHost("not a url") is UrlValidationResult.Invalid)
        assertTrue(UrlSecurityValidator.validateSyntaxAndHost("file:///etc/passwd") is UrlValidationResult.Invalid)
        assertTrue(UrlSecurityValidator.validateSyntaxAndHost("content://media/external/file/1") is UrlValidationResult.Invalid)
        assertTrue(UrlSecurityValidator.validateSyntaxAndHost("javascript:alert(1)") is UrlValidationResult.Invalid)
        assertTrue(UrlSecurityValidator.validateSyntaxAndHost("intent://scan/#Intent;end") is UrlValidationResult.Invalid)
    }

    @Test
    fun ssrfProtectionsBlockLocalhostPrivateAndLinkLocalAddresses() {
        assertTrue(UrlSecurityValidator.validateSyntaxAndHost("http://localhost:8080/admin") is UrlValidationResult.Invalid)
        assertTrue(UrlSecurityValidator.validateSyntaxAndHost("http://127.0.0.1/secret") is UrlValidationResult.Invalid)
        assertTrue(UrlSecurityValidator.validateSyntaxAndHost("http://192.168.1.1/router") is UrlValidationResult.Invalid)
        assertTrue(UrlSecurityValidator.validateSyntaxAndHost("http://10.0.0.5/internal") is UrlValidationResult.Invalid)
        assertTrue(UrlSecurityValidator.validateSyntaxAndHost("http://169.254.169.254/latest/meta-data") is UrlValidationResult.Invalid)

        val spoofedPrivateDns = DnsResolver {
            arrayOf(InetAddress.getByAddress("evil.example", byteArrayOf(127, 0, 0, 1)))
        }
        val check = UrlSecurityValidator.resolveAndVerifyPublicAddress("evil.example", spoofedPrivateDns)
        assertTrue(check.isFailure)

        val publicDns = DnsResolver {
            arrayOf(InetAddress.getByAddress("example.com", byteArrayOf(93.toByte(), 184.toByte(), 216.toByte(), 34)))
        }
        assertTrue(UrlSecurityValidator.resolveAndVerifyPublicAddress("example.com", publicDns).isSuccess)
    }

    @Test
    fun htmlMetadataParserHandlesOpenGraphFallbacksAndPartialPages() {
        val extractor = LinkMetadataExtractor()
        val validated = (UrlSecurityValidator.validateSyntaxAndHost("https://blog.example.com/posts/attention") as UrlValidationResult.Valid).url

        val fullHtml = """
            <html>
              <head>
                <title>Fallback Title</title>
                <meta property="og:title" content="Transformer Attention Explained" />
                <meta property="og:description" content="Visual guide to self-attention." />
                <meta property="og:site_name" content="Example AI Blog" />
                <meta property="og:type" content="article" />
                <meta property="og:image" content="/assets/thumb.png" />
                <meta name="author" content="Jane Researcher" />
              </head>
              <body>Ignored body</body>
            </html>
        """.trimIndent()

        val fullMeta = extractor.parseHtmlMetadata(fullHtml, validated.originalUrl, validated)
        assertEquals("Transformer Attention Explained", fullMeta.title)
        assertEquals("Visual guide to self-attention.", fullMeta.extractedDescription)
        assertEquals("Example AI Blog", fullMeta.siteName)
        assertEquals("Jane Researcher", fullMeta.creatorName)
        assertEquals("https://blog.example.com/assets/thumb.png", fullMeta.thumbnailUrl)
        assertEquals(SavedLinkContentType.ARTICLE, fullMeta.contentType)
        assertEquals(SavedLinkMetadataStatus.SUCCESS, fullMeta.metadataStatus)

        val titleOnlyHtml = "<html><head><title>Simple Docs Page</title></head></html>"
        val partialMeta = extractor.parseHtmlMetadata(titleOnlyHtml, validated.originalUrl, validated)
        assertEquals("Simple Docs Page", partialMeta.title)
        assertNull(partialMeta.extractedDescription)
        assertEquals(SavedLinkMetadataStatus.PARTIAL, partialMeta.metadataStatus)

        val emptyHtml = "<html><body><div>No head meta tags at all"
        val failedMeta = extractor.parseHtmlMetadata(emptyHtml, validated.originalUrl, validated)
        assertEquals("blog.example.com", failedMeta.title)
        assertEquals(SavedLinkMetadataStatus.FAILED, failedMeta.metadataStatus)
    }

    @Test
    fun youTubeOEmbedParserExtractsCreatorTitleAndThumbnail() {
        val extractor = LinkMetadataExtractor()
        val validated = (UrlSecurityValidator.validateSyntaxAndHost("https://youtu.be/dQw4w9WgXcQ") as UrlValidationResult.Valid).url
        val json = """
            {
              "title": "Dynamic Programming Full Course",
              "author_name": "Algorithms Lab",
              "provider_name": "YouTube",
              "thumbnail_url": "https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg"
            }
        """.trimIndent()

        val meta = extractor.parseYouTubeOEmbedJson(json, validated)!!
        assertEquals("Dynamic Programming Full Course", meta.title)
        assertEquals("Algorithms Lab", meta.creatorName)
        assertEquals("YouTube", meta.siteName)
        assertEquals("https://i.ytimg.com/vi/dQw4w9WgXcQ/hqdefault.jpg", meta.thumbnailUrl)
        assertEquals(SavedLinkContentType.YOUTUBE, meta.contentType)
        assertEquals(SavedLinkMetadataStatus.SUCCESS, meta.metadataStatus)
    }

    @Test
    fun metadataStorageLimitsAreEnforcedStrictly() {
        val extractor = LinkMetadataExtractor()
        val validated = (UrlSecurityValidator.validateSyntaxAndHost("https://example.org/long") as UrlValidationResult.Valid).url
        val hugeTitle = "TitleWord ".repeat(80)
        val hugeDesc = "DescriptionSentence ".repeat(120)
        val hugeAuthor = "AuthorName ".repeat(40)
        val hugeSite = "SiteName ".repeat(30)

        val html = """
            <html><head>
              <meta property="og:title" content="$hugeTitle" />
              <meta property="og:description" content="$hugeDesc" />
              <meta name="author" content="$hugeAuthor" />
              <meta property="og:site_name" content="$hugeSite" />
            </head></html>
        """.trimIndent()

        val meta = extractor.parseHtmlMetadata(html, validated.originalUrl, validated)
        assertTrue(meta.title.length <= LinkMetadataLimits.MAX_TITLE_CHARS)
        assertTrue((meta.extractedDescription?.length ?: 0) <= LinkMetadataLimits.MAX_EXTRACTED_DESCRIPTION_CHARS)
        assertTrue((meta.creatorName?.length ?: 0) <= LinkMetadataLimits.MAX_CREATOR_CHARS)
        assertTrue(meta.siteName.length <= LinkMetadataLimits.MAX_SITE_NAME_CHARS)
    }

    @Test
    fun linkEmbeddingTextOmitsTechnicalFieldsAndIncludesDescriptions() {
        val link = SavedLinkEntity(
            id = 42L,
            originalUrl = "https://www.youtube.com/watch?v=dp123",
            normalizedUrl = "https://www.youtube.com/watch?v=dp123",
            title = "Dynamic Programming Explained",
            userDescription = "Useful for Codeforces preparation.",
            extractedDescription = "Intro to memoization and tabulation.",
            siteName = "YouTube",
            creatorName = "Code Academy",
            thumbnailUrl = "https://i.ytimg.com/vi/dp123/hqdefault.jpg",
            thumbnailLocalPath = "/data/user/0/com.quickdocs.app/files/link_thumbs/abc.jpg",
            contentType = SavedLinkContentType.YOUTUBE,
            metadataStatus = SavedLinkMetadataStatus.SUCCESS,
            createdAt = 1700000000000L,
            updatedAt = 1700000000000L,
        )

        val text = SavedLinkTextBuilder.buildEmbeddingText(link)
        assertTrue(text.contains("Dynamic Programming Explained"))
        assertTrue(text.contains("YouTube"))
        assertTrue(text.contains("Code Academy"))
        assertTrue(text.contains("Useful for Codeforces preparation."))
        assertTrue(text.contains("Intro to memoization and tabulation."))
        assertFalse(text.contains("hqdefault.jpg"))
        assertFalse(text.contains("1700000000000"))

        val fts = FtsIndexManager.buildSafeFtsQuery("videos about dp")!!
        assertTrue(fts.contains("\"videos\"*") || fts.contains("\"video\"*"))
    }
}
