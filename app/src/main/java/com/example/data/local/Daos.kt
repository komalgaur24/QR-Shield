package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ScanDao {
    @Query("SELECT * FROM scans ORDER BY timestampMillis DESC")
    fun observeAllScans(): Flow<List<ScanEntity>>

    @Query("SELECT * FROM scans WHERE scanId = :scanId LIMIT 1")
    fun observeScanById(scanId: String): Flow<ScanEntity?>

    @Query("SELECT * FROM scans WHERE scanId = :scanId LIMIT 1")
    suspend fun getScanById(scanId: String): ScanEntity?

    @Query("SELECT COUNT(*) FROM scans WHERE registrableDomain = :domain AND (verdict = 'HIGHLY_MALICIOUS' OR verdict = 'RISKY')")
    suspend fun countRiskyDomainHits(domain: String): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertScan(scan: ScanEntity)

    @Query("UPDATE scans SET overriddenByRole = :role, overrideJustification = :justification, overrideExpiresAtMillis = :expiresAtMillis, policyAction = 'ALLOW' WHERE scanId = :scanId")
    suspend fun recordOverride(scanId: String, role: String, justification: String, expiresAtMillis: Long)

    @Query("UPDATE scans SET reportedLocationNote = :locationNote WHERE scanId = :scanId")
    suspend fun recordLocationReport(scanId: String, locationNote: String)

    @Query("UPDATE scans SET toctouStatus = :toctouStatus, toctouCheckedAtMillis = :checkedAtMillis, isPreliminary = 0, verdict = :verdict, policyAction = :policyAction, riskScore = :riskScore, findingsJson = :findingsJson, familyScoresJson = :familyScoresJson WHERE scanId = :scanId")
    suspend fun updateAfterToctou(
        scanId: String,
        toctouStatus: String,
        checkedAtMillis: Long,
        verdict: String,
        policyAction: String,
        riskScore: Int,
        findingsJson: String,
        familyScoresJson: String,
    )

    @Query("DELETE FROM scans WHERE scanId = :scanId")
    suspend fun deleteScan(scanId: String)

    @Query("DELETE FROM scans")
    suspend fun clearAllScans()
}

@Dao
interface AuditDao {
    @Query("SELECT * FROM audit_logs ORDER BY seq DESC")
    fun observeAuditLogsDesc(): Flow<List<AuditEntryEntity>>

    @Query("SELECT * FROM audit_logs ORDER BY seq ASC")
    suspend fun getAllAuditLogsAsc(): List<AuditEntryEntity>

    @Query("SELECT * FROM audit_logs ORDER BY seq DESC LIMIT 1")
    suspend fun getLatestAuditEntry(): AuditEntryEntity?

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAuditEntry(entry: AuditEntryEntity): Long

    @Query("DELETE FROM audit_logs")
    suspend fun clearAuditLogs()
}

@Dao
interface AuditCheckpointDao {
    @Query("SELECT * FROM audit_checkpoints ORDER BY seq DESC LIMIT 1")
    suspend fun getLatestCheckpoint(): AuditCheckpointEntity?

    @Query("SELECT COUNT(*) FROM audit_checkpoints")
    fun observeCheckpointCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCheckpoint(checkpoint: AuditCheckpointEntity): Long

    @Query("DELETE FROM audit_checkpoints")
    suspend fun clearCheckpoints()
}

@Dao
interface VerdictHistoryDao {
    @Query("SELECT * FROM verdict_history WHERE scanId = :scanId ORDER BY timestampMillis DESC")
    fun observeHistoryForScan(scanId: String): Flow<List<VerdictHistoryEntity>>

    @Query("SELECT * FROM verdict_history WHERE scanId = :scanId ORDER BY timestampMillis ASC")
    suspend fun getHistoryForScanAsc(scanId: String): List<VerdictHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entry: VerdictHistoryEntity): Long

    @Query("DELETE FROM verdict_history")
    suspend fun clearAllHistory()
}

@Dao
interface ListEntryDao {
    @Query("SELECT * FROM list_entries ORDER BY createdAtMillis DESC")
    fun observeAllEntries(): Flow<List<ListEntryEntity>>

    @Query("SELECT pattern FROM list_entries WHERE listType = :listType")
    suspend fun getPatternsByType(listType: String): List<String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertEntry(entry: ListEntryEntity)

    @Query("DELETE FROM list_entries WHERE id = :id")
    suspend fun deleteEntry(id: Long)
}

@Dao
interface TrustedSpotDao {
    @Query("SELECT * FROM trusted_spots ORDER BY createdAtMillis DESC")
    fun observeAllSpots(): Flow<List<TrustedSpotEntity>>

    @Query("SELECT * FROM trusted_spots ORDER BY createdAtMillis DESC")
    suspend fun getAllSpots(): List<TrustedSpotEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSpot(spot: TrustedSpotEntity)

    @Query("DELETE FROM trusted_spots WHERE spotId = :spotId")
    suspend fun deleteSpot(spotId: String)

    @Query("DELETE FROM trusted_spots")
    suspend fun clearAllSpots()
}
