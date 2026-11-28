package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "scans",
    indices = [
        Index(value = ["payloadSha256"]),
        Index(value = ["timestampMillis"]),
        Index(value = ["verdict"]),
        Index(value = ["registrableDomain"]),
    ],
)
data class ScanEntity(
    @PrimaryKey val scanId: String,
    val timestampMillis: Long,
    val source: String,
    val payloadType: String,
    val rawPayloadRedacted: String,
    val normalizedUrl: String,
    val defangedDisplay: String,
    val host: String,
    val registrableDomain: String,
    val payloadSha256: String,
    val riskScore: Int,
    val confidence: Double,
    val verdict: String,
    val policyAction: String,
    val hardRuleTriggered: String?,
    val incompleteAnalysis: Boolean,
    val corroboratingFamilies: Int,
    val familyScoresJson: String,
    val findingsJson: String,
    val attackChainJson: String,
    val confusableSpansJson: String,
    val detectedCodeCount: Int,
    val userReportedSticker: Boolean,
    val isDemo: Boolean = false,
    val authenticityJson: String = "{}",
    val scanSnapshotJson: String? = null,
    val calibrationMode: String = "none",
    val modelVersion: String,
    val ruleVersion: String,
    val policyVersion: String,
    val analysisLatencyMs: Long,
    val isPreliminary: Boolean,
    val overriddenByRole: String? = null,
    val overrideJustification: String? = null,
    val overrideExpiresAtMillis: Long? = null,
    val reportedLocationNote: String? = null,
    val toctouStatus: String = "NOT_CHECKED",
    val toctouCheckedAtMillis: Long? = null,
)

@Entity(tableName = "audit_logs")
data class AuditEntryEntity(
    @PrimaryKey(autoGenerate = true) val seq: Long = 0,
    val timestampMillis: Long,
    val actorRole: String,
    val action: String,
    val targetObject: String,
    val details: String,
    val prevHash: String,
    val entryHash: String,
)

@Entity(tableName = "audit_checkpoints")
data class AuditCheckpointEntity(
    @PrimaryKey(autoGenerate = true) val checkpointId: Long = 0,
    val seq: Long,
    val entryHash: String,
    val timestampMillis: Long,
    val kid: String,
    val signatureHex: String,
)

@Entity(
    tableName = "verdict_history",
    indices = [Index(value = ["scanId"]), Index(value = ["timestampMillis"])],
)
data class VerdictHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val scanId: String,
    val timestampMillis: Long,
    val checkType: String, // "SCAN_TIME" | "OPEN_TIME_N13" | "MANUAL_RECHECK" | "OVERRIDE"
    val verdict: String,
    val policyAction: String,
    val riskScore: Int,
    val driftSummary: String,
    val detailsJson: String = "{}",
)

@Entity(
    tableName = "list_entries",
    indices = [Index(value = ["pattern", "listType"], unique = true)],
)
data class ListEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val listType: String, // "ALLOW" or "BLOCK"
    val pattern: String,
    val note: String,
    val createdAtMillis: Long,
)

@Entity(
    tableName = "trusted_spots",
    indices = [Index(value = ["registrableDomain"]), Index(value = ["createdAtMillis"])],
)
data class TrustedSpotEntity(
    @PrimaryKey val spotId: String,
    val name: String,
    val registrableDomain: String,
    val addressFingerprint: String,
    val expectedDisplay: String,
    val coarseLat: Double? = null,
    val coarseLon: Double? = null,
    val createdAtMillis: Long,
)
