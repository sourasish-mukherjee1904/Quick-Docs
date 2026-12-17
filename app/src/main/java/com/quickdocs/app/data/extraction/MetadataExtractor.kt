package com.quickdocs.app.data.extraction

import com.quickdocs.app.data.local.entity.DocumentMetadataEntity
import java.util.Locale

data class ExtractedMetadata(
    val category: String?,
    val dates: List<String>,
    val amounts: List<String>,
    val invoiceNumbers: List<String>,
    val policyNumbers: List<String>,
    val organisations: List<String>,
    val personNames: List<String>,
    val productNames: List<String>,
    val keywords: List<String>,
) {
    fun toEntity(documentId: Long, now: Long = System.currentTimeMillis()): DocumentMetadataEntity {
        return DocumentMetadataEntity(
            documentId = documentId,
            category = category,
            datesJoined = dates.joinOrNull(),
            amountsJoined = amounts.joinOrNull(),
            invoiceNumbersJoined = invoiceNumbers.joinOrNull(),
            policyNumbersJoined = policyNumbers.joinOrNull(),
            organisationsJoined = organisations.joinOrNull(),
            personNamesJoined = personNames.joinOrNull(),
            productNamesJoined = productNames.joinOrNull(),
            keywordsJoined = keywords.joinOrNull(),
            source = "DETERMINISTIC",
            updatedAt = now,
        )
    }

    private fun List<String>.joinOrNull(): String? =
        if (isEmpty()) null else joinToString(SEPARATOR)

    companion object {
        const val SEPARATOR = " | "
    }
}

/**
 * Deterministic regex & rule-based metadata extractor.
 * Strictly avoids fabricating missing values: unavailable fields stay null/empty.
 */
class MetadataExtractor {

    private val dateRegex = Regex(
        """\b(?:\d{4}-\d{2}-\d{2}|\d{1,2}[/-]\d{1,2}[/-]\d{2,4}|\d{1,2}\s+(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*\.?,?\s+\d{2,4}|(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*\s+\d{1,2},?\s+\d{4})\b""",
        RegexOption.IGNORE_CASE,
    )

    private val currencyAmountRegex = Regex(
        """(?:₹|Rs\.?|INR|USD|\$|EUR|€|£)\s?\d[\d,]*(?:\.\d{1,2})?""",
        RegexOption.IGNORE_CASE,
    )

    private val labeledAmountRegex = Regex(
        """(?i)\b(?:Grand\s+Total|Total\s+Amount|Net\s+Payable|Amount\s+Paid|Total|Premium|Subtotal)\s*[:\-]?\s*(?:₹|Rs\.?|INR|\$|EUR|USD)?\s*(\d[\d,]*(?:\.\d{1,2})?)""",
    )

    private val invoiceNumberRegex = Regex(
        """(?i)\b(?:Tax\s+Invoice|Invoice|Bill|Receipt|Order)\s*(?:No\.?|Number|ID|#)\s*[:\-]?\s*([A-Z0-9][A-Z0-9\-/]{2,24})\b""",
    )

    private val policyNumberRegex = Regex(
        """(?i)\b(?:Policy|Claim|Certificate|Enrollment|Roll|Registration|Account)\s*(?:No\.?|Number|ID|#)\s*[:\-]?\s*([A-Z0-9][A-Z0-9\-/]{3,24})\b""",
    )

    private val orgLabelRegex = Regex(
        """(?im)^(?:Sold\s+By|Issued\s+By|Billed\s+By|Insurer|Bank|University|College|Hospital|Clinic|Company|Merchant|Vendor)\s*[:\-]\s*([^\n]{3,60})$""",
    )

    private val orgSuffixRegex = Regex(
        """\b([A-Z][A-Za-z0-9&.\- ]{2,40}\s+(?:Pvt\.?\s+Ltd\.?|Private\s+Limited|Limited|Ltd\.?|Inc\.?|LLC|Bank|University|Hospital|Insurance))\b""",
    )

    private val personLabelRegex = Regex(
        """(?im)^(?:Customer\s+Name|Billed\s+To|Patient\s+Name|Student\s+Name|Candidate\s+Name|Policyholder|Holder\s+Name|Name)\s*[:\-]\s*([A-Za-z][A-Za-z. ]{2,45})$""",
    )

    private val productLabelRegex = Regex(
        """(?im)^(?:Product(?:\s+Name)?|Model(?:\s+Name)?|Device|Item(?:\s+Description)?)\s*[:\-]\s*([^\n]{3,60})$""",
    )

    fun extract(fileName: String, fullText: String): ExtractedMetadata {
        val sampleText = fullText.take(50_000)
        val combinedForCategory = "$fileName\n$sampleText".lowercase(Locale.ROOT)

        val category = classifyCategory(combinedForCategory)
        val dates = dateRegex.findAll(sampleText)
            .map { it.value.trim() }
            .distinct()
            .take(6)
            .toList()

        val amounts = buildList {
            currencyAmountRegex.findAll(sampleText).forEach { add(it.value.trim()) }
            labeledAmountRegex.findAll(sampleText).forEach { match ->
                val raw = match.groupValues[1].trim()
                if (raw.any(Char::isDigit)) add(raw)
            }
        }.distinct().take(6)

        val invoiceNumbers = invoiceNumberRegex.findAll(sampleText)
            .map { it.groupValues[1].trim() }
            .filter { it.any(Char::isDigit) }
            .distinct()
            .take(5)
            .toList()

        val policyNumbers = policyNumberRegex.findAll(sampleText)
            .map { it.groupValues[1].trim() }
            .filter { it.any(Char::isDigit) }
            .distinct()
            .take(5)
            .toList()

        val organisations = buildList {
            orgLabelRegex.findAll(sampleText).forEach { add(cleanField(it.groupValues[1])) }
            orgSuffixRegex.findAll(sampleText).forEach { add(cleanField(it.groupValues[1])) }
        }.filter { it.length >= 3 }.distinct().take(5)

        val personNames = personLabelRegex.findAll(sampleText)
            .map { cleanField(it.groupValues[1]) }
            .filter { it.length >= 3 }
            .distinct()
            .take(4)
            .toList()

        val productNames = productLabelRegex.findAll(sampleText)
            .map { cleanField(it.groupValues[1]) }
            .filter { it.length >= 3 }
            .distinct()
            .take(5)
            .toList()

        val keywords = extractTopKeywords(sampleText, limit = 10)

        return ExtractedMetadata(
            category = category,
            dates = dates,
            amounts = amounts,
            invoiceNumbers = invoiceNumbers,
            policyNumbers = policyNumbers,
            organisations = organisations,
            personNames = personNames,
            productNames = productNames,
            keywords = keywords,
        )
    }

    private fun classifyCategory(lowerText: String): String? {
        val rules = listOf(
            "Timetable" to listOf("timetable", "time table", "day name", "class schedule", "mon", "tue", "wed", "thur", "fri"),
            "Invoice" to listOf("tax invoice", "invoice no", "invoice #", "billed to", "gstin", "subtotal", "grand total", "hsn"),
            "Receipt" to listOf("receipt", "payment received", "paid via", "upi", "transaction id", "order summary"),
            "Warranty" to listOf("warranty", "warranty card", "warranty period", "imei", "serial no", "manufacturing defect"),
            "Insurance" to listOf("insurance", "policy no", "policyholder", "sum insured", "premium", "nominee", "claim"),
            "Academic" to listOf("marksheet", "semester", "cgpa", "sgpa", "transcript", "university", "grade card", "examination"),
            "Certificate" to listOf("certificate", "hereby certified", "awarded to", "completion", "diploma"),
            "Identity" to listOf("passport", "aadhaar", "pan card", "driving licence", "driver license", "date of birth", "government of"),
            "Medical" to listOf("patient", "diagnosis", "prescription", "laboratory", "blood", "hospital", "doctor", "rx"),
        )

        var bestCategory: String? = null
        var bestScore = 0
        for ((category, terms) in rules) {
            val score = terms.count { term -> lowerText.contains(term) }
            if (score > bestScore) {
                bestScore = score
                bestCategory = category
            }
        }
        return if (bestScore >= 2) bestCategory else null
    }

    private fun extractTopKeywords(text: String, limit: Int): List<String> {
        if (text.isBlank()) return emptyList()
        val counts = HashMap<String, Int>()
        wordRegex.findAll(text.lowercase(Locale.ROOT)).forEach { match ->
            val word = match.value
            if (word.length >= 4 && word !in stopWords && !word.all(Char::isDigit)) {
                counts[word] = (counts[word] ?: 0) + 1
            }
        }
        return counts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(limit)
            .map { it.key }
    }

    private fun cleanField(raw: String): String =
        raw.replace(Regex("\\s+"), " ").trim().trimEnd(',', ';', '.')

    companion object {
        private val wordRegex = Regex("[a-z0-9]{4,}")
        private val stopWords = setOf(
            "this", "that", "with", "from", "your", "have", "will", "been", "were", "they",
            "their", "there", "which", "when", "where", "what", "about", "into", "over",
            "under", "page", "sheet", "total", "date", "number", "name", "amount", "document",
            "please", "thank", "here", "only", "also", "more", "than", "such", "some", "each",
        )
    }
}
