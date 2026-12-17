package com.quickdocs.app.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

@Entity(
    tableName = "document_metadata",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class DocumentMetadataEntity(
    @PrimaryKey
    val documentId: Long,
    val category: String? = null,
    val datesJoined: String? = null,
    val amountsJoined: String? = null,
    val invoiceNumbersJoined: String? = null,
    val policyNumbersJoined: String? = null,
    val organisationsJoined: String? = null,
    val personNamesJoined: String? = null,
    val productNamesJoined: String? = null,
    val keywordsJoined: String? = null,
    val source: String = "DETERMINISTIC",
    val updatedAt: Long = System.currentTimeMillis(),
)
