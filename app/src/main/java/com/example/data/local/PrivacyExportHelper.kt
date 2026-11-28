package com.example.data.local

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.detection.PolicySettings
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Serializable
data class ExportedScanRecord(
    val scanId: String,
    val timestampMillis: Long,
    val source: String,
    val payloadType: String,
    val defangedDisplay: String,
    val host: String,
    val registrableDomain: String,
    val riskScore: Int,
    val verdict: String,
    val policyAction: String,
    val isDemo: Boolean,
)

@Serializable
data class ExportedTrustedSpotRecord(
    val spotId: String,
    val name: String,
    val registrableDomain: String,
    val addressFingerprint: String,
    val expectedDisplay: String,
    val coarseLat: Double?,
    val coarseLon: Double?,
    val createdAtMillis: Long,
)

@Serializable
data class ExportedListRuleRecord(
    val listType: String,
    val pattern: String,
    val note: String,
    val createdAtMillis: Long,
)

@Serializable
data class ExportedAuditSummaryRecord(
    val seq: Long,
    val timestampMillis: Long,
    val action: String,
    val actorRole: String,
    val targetObject: String,
    val details: String,
    val entryHashShort: String,
)

@Serializable
data class PrivacyExportBundle(
    val format: String = "QRShield-Local-Privacy-Export-v1",
    val exportedAtIso: String,
    val note: String = "Stored strictly on-device. Private keys and PIN hashes are never exported.",
    val policy: PolicySettings,
    val elderModeEnabled: Boolean,
    val scamBestStreak: Int,
    val scamTotalCorrect: Int,
    val scamUnlockedBadges: List<String>,
    val scans: List<ExportedScanRecord>,
    val trustedSpots: List<ExportedTrustedSpotRecord>,
    val lists: List<ExportedListRuleRecord>,
    val auditEntries: List<ExportedAuditSummaryRecord>,
)

object PrivacyExportHelper {
    private val json = Json { prettyPrint = true; ignoreUnknownKeys = true; encodeDefaults = true }

    fun exportAllUserData(
        context: Context,
        preferences: UserPreferences,
        scans: List<ScanEntity>,
        spots: List<TrustedSpotEntity>,
        lists: List<ListEntryEntity>,
        auditEntries: List<AuditEntryEntity>,
    ): Pair<File, Uri> {
        val dir = File(context.cacheDir, "privacy_exports").apply { mkdirs() }
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        val bundle = PrivacyExportBundle(
            exportedAtIso = fmt.format(Date()),
            policy = preferences.policy,
            elderModeEnabled = preferences.elderModeEnabled,
            scamBestStreak = preferences.scamBestStreak,
            scamTotalCorrect = preferences.scamTotalCorrect,
            scamUnlockedBadges = preferences.scamUnlockedBadges.sorted(),
            scans = scans.map {
                ExportedScanRecord(
                    scanId = it.scanId,
                    timestampMillis = it.timestampMillis,
                    source = it.source,
                    payloadType = it.payloadType,
                    defangedDisplay = it.defangedDisplay,
                    host = it.host,
                    registrableDomain = it.registrableDomain,
                    riskScore = it.riskScore,
                    verdict = it.verdict,
                    policyAction = it.policyAction,
                    isDemo = it.isDemo,
                )
            },
            trustedSpots = spots.map {
                ExportedTrustedSpotRecord(
                    spotId = it.spotId,
                    name = it.name,
                    registrableDomain = it.registrableDomain,
                    addressFingerprint = it.addressFingerprint,
                    expectedDisplay = it.expectedDisplay,
                    coarseLat = it.coarseLat,
                    coarseLon = it.coarseLon,
                    createdAtMillis = it.createdAtMillis,
                )
            },
            lists = lists.map {
                ExportedListRuleRecord(
                    listType = it.listType,
                    pattern = it.pattern,
                    note = it.note,
                    createdAtMillis = it.createdAtMillis,
                )
            },
            auditEntries = auditEntries.map {
                ExportedAuditSummaryRecord(
                    seq = it.seq,
                    timestampMillis = it.timestampMillis,
                    action = it.action,
                    actorRole = it.actorRole,
                    targetObject = it.targetObject,
                    details = it.details,
                    entryHashShort = it.entryHash.take(12),
                )
            },
        )
        val file = File(dir, "qrshield_privacy_export.json")
        file.writeText(json.encodeToString(bundle), Charsets.UTF_8)
        val uri = runCatching {
            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        }.getOrElse {
            Uri.fromFile(file)
        }
        return file to uri
    }
}
