package com.quickdocs.app

import com.quickdocs.app.data.extraction.MetadataExtractor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataExtractorTests {

    private val extractor = MetadataExtractor()

    @Test
    fun extractsInvoiceMetadataDeterministically() {
        val text = """
            Tax Invoice
            Sold By: Motorola Mobility Pvt. Ltd.
            Billed To: Aarav Sharma
            Invoice No: INV-2025-88412
            Date: 14 Aug 2025
            Product: Motorola Edge 70 Fusion
            Grand Total: ₹24,999.00
            GSTIN: 29ABCDE1234F1Z5
        """.trimIndent()

        val meta = extractor.extract("phone_invoice.pdf", text)
        assertEquals("Invoice", meta.category)
        assertTrue(meta.invoiceNumbers.contains("INV-2025-88412"))
        assertTrue(meta.dates.contains("14 Aug 2025"))
        assertTrue(meta.amounts.any { it.contains("24,999.00") })
        assertTrue(meta.organisations.any { it.contains("Motorola Mobility") })
        assertTrue(meta.personNames.contains("Aarav Sharma"))
        assertTrue(meta.productNames.contains("Motorola Edge 70 Fusion"))
    }

    @Test
    fun extractsInsurancePolicyMetadata() {
        val text = """
            Health Insurance Policy Schedule
            Insurer: Star Health Insurance
            Policy No: POL-7741-9902
            Policyholder: Meera Nair
            Premium: INR 12,500
            Effective Date: 2025-09-01
        """.trimIndent()

        val meta = extractor.extract("policy_schedule.pdf", text)
        assertEquals("Insurance", meta.category)
        assertTrue(meta.policyNumbers.contains("POL-7741-9902"))
        assertTrue(meta.dates.contains("2025-09-01"))
        assertTrue(meta.amounts.any { it.contains("12,500") })
        assertTrue(meta.personNames.contains("Meera Nair"))
    }

    @Test
    fun doesNotFabricateMissingFields() {
        val meta = extractor.extract("random_note.txt", "Buy milk and eggs tomorrow morning.")
        assertNull(meta.category)
        assertTrue(meta.invoiceNumbers.isEmpty())
        assertTrue(meta.policyNumbers.isEmpty())
        assertTrue(meta.amounts.isEmpty())
        assertTrue(meta.personNames.isEmpty())
    }
}
