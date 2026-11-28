package com.example.data

import com.example.data.local.AuditCheckpointDao
import com.example.data.local.AuditCheckpointEntity
import com.example.data.local.AuditDao
import com.example.data.local.AuditEntryEntity
import com.example.data.local.AuditVerificationResult
import com.example.data.local.CryptoAuditManager
import com.example.data.local.ListEntryDao
import com.example.data.local.ListEntryEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.ScanDao
import com.example.data.local.ScanEntity
import com.example.data.local.TrustedSpotDao
import com.example.data.local.TrustedSpotEntity
import com.example.data.local.UserPreferences
import com.example.data.local.VerdictHistoryDao
import com.example.data.local.VerdictHistoryEntity
import com.example.detection.AttackChainStep
import com.example.detection.AuthenticityResult
import com.example.detection.ConfusableSpan
import com.example.detection.DetectionEngine
import com.example.detection.DetectionInput
import com.example.detection.DetectorFinding
import com.example.detection.DetectorStatus
import com.example.detection.DriftDiff
import com.example.detection.EvidenceFamily
import com.example.detection.FamilyScore
import com.example.detection.PageSnapshot
import com.example.detection.PayloadParser
import com.example.detection.PayloadType
import com.example.detection.PolicyAction
import com.example.detection.PolicySettings
import com.example.detection.QrAuthVerifier
import com.example.detection.ScanAnalysisResult
import com.example.detection.ScanSource
import com.example.detection.Severity
import com.example.detection.ToctouGate
import com.example.detection.TrustedSpotMatcher
import com.example.detection.Verdict
import com.example.network.HttpFetchConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID
import kotlin.math.max

data class PolicySimDiff(
    val scanId: String,
    val defangedDisplay: String,
    val oldVerdict: String,
    val newVerdict: String,
    val oldAction: String,
    val newAction: String,
)

data class OpenGateOutcome(
    val diff: DriftDiff,
    val allowedToOpen: Boolean,
    val updatedVerdict: String,
    val updatedAction: String,
)

class QRShieldRepository(
    private val scanDao: ScanDao,
    private val auditDao: AuditDao,
    private val auditCheckpointDao: AuditCheckpointDao,
    private val verdictHistoryDao: VerdictHistoryDao,
    private val listEntryDao: ListEntryDao,
    private val trustedSpotDao: TrustedSpotDao,
    val preferencesRepository: PreferencesRepository,
) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    val scansFlow: Flow<List<ScanEntity>> = scanDao.observeAllScans()
    val auditLogsFlow: Flow<List<AuditEntryEntity>> = auditDao.observeAuditLogsDesc()
    val checkpointCountFlow: Flow<Int> = auditCheckpointDao.observeCheckpointCount()
    val listEntriesFlow: Flow<List<ListEntryEntity>> = listEntryDao.observeAllEntries()
    val trustedSpotsFlow: Flow<List<TrustedSpotEntity>> = trustedSpotDao.observeAllSpots()
    val preferencesFlow: Flow<UserPreferences> = preferencesRepository.preferencesFlow

    fun observeScan(scanId: String): Flow<ScanEntity?> = scanDao.observeScanById(scanId)

    fun observeVerdictHistory(scanId: String): Flow<List<VerdictHistoryEntity>> =
        verdictHistoryDao.observeHistoryForScan(scanId)

    suspend fun getVerdictHistoryAsc(scanId: String): List<VerdictHistoryEntity> =
        verdictHistoryDao.getHistoryForScanAsc(scanId)

    /**
     * R1/R3: Do NOT pre-populate synthetic allowlist/blocklist domains or fake scans.
     * Local database starts genuinely clean with empty states.
     */
    suspend fun ensureSeededDefaults() {
        // Intentionally empty — real empty states when no user rules or scans exist.
    }

    suspend fun scanAndPersist(
        rawPayload: String,
        source: ScanSource,
        detectedCodeCount: Int = 1,
        userReportedSticker: Boolean = false,
        isDemo: Boolean = (source == ScanSource.DEMO_LAB),
        devicePostureRisky: Boolean = false,
        devicePostureReason: String = "",
    ): ScanEntity {
        val prefs = preferencesFlow.first()
        val parsedPreview = PayloadParser.parse(rawPayload)
        val allowPatterns = listEntryDao.getPatternsByType("ALLOW")
        val blockPatterns = listEntryDao.getPatternsByType("BLOCK")
        val priorHits = if (parsedPreview.registrableDomain.isNotEmpty()) {
            scanDao.countRiskyDomainHits(parsedPreview.registrableDomain)
        } else {
            0
        }

        val authenticity = withContext(Dispatchers.IO) {
            QrAuthVerifier.verify(
                parsed = parsedPreview,
                offlineOnly = prefs.policy.privacyLocalOnly,
            )
        }

        val scanSnapshot = if (!prefs.policy.privacyLocalOnly && parsedPreview.payloadType == PayloadType.URL) {
            withContext(Dispatchers.IO) {
                runCatching {
                    ToctouGate.captureSnapshot(
                        parsedPreview.normalizedUrl,
                        HttpFetchConfig(timeoutMs = 2500),
                    )
                }.getOrNull()
            }
        } else {
            null
        }

        val result = DetectionEngine.analyze(
            DetectionInput(
                rawPayload = rawPayload,
                source = source,
                detectedCodeCount = detectedCodeCount,
                userReportedSticker = userReportedSticker,
                isDemo = isDemo,
                policy = prefs.policy,
                allowlistPatterns = allowPatterns,
                blocklistPatterns = blockPatterns,
                priorMaliciousDomainHits = priorHits,
                devicePostureRisky = devicePostureRisky,
                devicePostureReason = devicePostureReason,
                authenticity = authenticity,
            )
        )

        val entity = result.toEntity(scanSnapshot)
        scanDao.insertScan(entity)

        verdictHistoryDao.insertHistory(
            VerdictHistoryEntity(
                scanId = entity.scanId,
                timestampMillis = entity.timestampMillis,
                checkType = "SCAN_TIME",
                verdict = entity.verdict,
                policyAction = entity.policyAction,
                riskScore = entity.riskScore,
                driftSummary = if (scanSnapshot != null) {
                    "Initial on-device analysis + live snapshot captured (${scanSnapshot.finalRegistrableDomain})"
                } else {
                    "Initial on-device analysis (preliminary; offline snapshot skipped)"
                },
                detailsJson = entity.authenticityJson,
            )
        )

        appendAuditEntry(
            actorRole = prefs.policy.role,
            action = if (isDemo) "DEMO_SCAN_${result.verdict.name}" else "SCAN_${result.verdict.name}",
            targetObject = entity.scanId.take(12),
            details = "score=${result.riskScore} action=${result.policyAction.name} auth=${result.authenticity.status} demo=$isDemo sha=${result.payloadSha256.take(12)}",
        )

        return entity
    }

    /**
     * N13 TOCTOU Safe-Open Gate: executes a bounded re-check on Dispatchers.IO before opening a URL
     * and fails closed to WARN if timeout/error/drift occurs.
     */
    suspend fun runOpenTimeToctouCheck(
        scan: ScanEntity,
        checkType: String = "OPEN_TIME_N13",
        fetchConfig: HttpFetchConfig = HttpFetchConfig(timeoutMs = 3000),
    ): OpenGateOutcome {
        val baseline = scan.scanSnapshotJson?.let {
            runCatching { json.decodeFromString<PageSnapshot>(it) }.getOrNull()
        }
        val diff = withContext(Dispatchers.IO) {
            ToctouGate.evaluateOpenTimeGate(
                scanTimeUrl = scan.normalizedUrl,
                scanTimeSnapshot = baseline,
                config = fetchConfig,
            )
        }

        val now = System.currentTimeMillis()
        val existingFindings = decodeFindings(scan).toMutableList()
        val existingFamilies = decodeFamilyScores(scan).toMutableList()

        val newToctouStatus: String
        var newScore = scan.riskScore
        var newVerdict = scan.verdict
        var newAction = scan.policyAction

        when {
            diff.hasDrift -> {
                newToctouStatus = "DRIFT_DETECTED"
                val severeDrift = diff.changes.any {
                    it.contains("password", ignoreCase = true) ||
                        it.contains("Cross-origin", ignoreCase = true) ||
                        it.contains("Final domain drifted", ignoreCase = true)
                }
                newScore = max(scan.riskScore, if (severeDrift) 78 else 55)
                newVerdict = if (severeDrift && newScore >= 70) Verdict.HIGHLY_MALICIOUS.name else Verdict.RISKY.name
                newAction = if (newVerdict == Verdict.HIGHLY_MALICIOUS.name) PolicyAction.BLOCK.name else PolicyAction.WARN.name
                existingFindings.add(
                    0,
                    DetectorFinding(
                        id = "N13_TOCTOU",
                        family = EvidenceFamily.REDIRECT.name,
                        title = "Open-Time Content / Target Drift (N13)",
                        score = if (severeDrift) 0.88 else 0.60,
                        confidence = 0.94,
                        severity = if (severeDrift) Severity.CRITICAL.name else Severity.HIGH.name,
                        evidence = diff.changes.joinToString("; "),
                        explanation = "Live destination changed between scan time and tap time.",
                        referenceIds = listOf(22, 23),
                        where = "ONDEVICE_LIVE",
                        status = DetectorStatus.REAL.name,
                    ),
                )
                val redIdx = existingFamilies.indexOfFirst { it.family == EvidenceFamily.REDIRECT.name }
                if (redIdx >= 0) {
                    val cur = existingFamilies[redIdx]
                    existingFamilies[redIdx] = cur.copy(
                        probability = max(cur.probability, if (severeDrift) 0.88 else 0.60),
                        triggeredCount = cur.triggeredCount + 1,
                        status = DetectorStatus.REAL.name,
                    )
                }
            }
            diff.timedOutOrFailed -> {
                newToctouStatus = "TIMEOUT_WARN"
                newScore = max(scan.riskScore, 35)
                if (newVerdict == Verdict.SAFE.name) {
                    newVerdict = Verdict.RISKY.name
                    newAction = PolicyAction.WARN.name
                }
                existingFindings.add(
                    0,
                    DetectorFinding(
                        id = "N13_TOCTOU",
                        family = EvidenceFamily.REDIRECT.name,
                        title = "Open-Time Re-Check Timed Out (Fail-Closed)",
                        score = 0.40,
                        confidence = 0.65,
                        severity = Severity.MEDIUM.name,
                        evidence = diff.summary,
                        explanation = "Destination did not finish re-checking within 3s budget; fail-closed to WARN.",
                        referenceIds = listOf(17, 22),
                        where = "ONDEVICE_LIVE",
                        status = DetectorStatus.DEGRADED.name,
                    ),
                )
            }
            else -> {
                newToctouStatus = "CLEAN"
            }
        }

        scanDao.updateAfterToctou(
            scanId = scan.scanId,
            toctouStatus = newToctouStatus,
            checkedAtMillis = now,
            verdict = newVerdict,
            policyAction = newAction,
            riskScore = newScore,
            findingsJson = json.encodeToString(existingFindings),
            familyScoresJson = json.encodeToString(existingFamilies),
        )

        verdictHistoryDao.insertHistory(
            VerdictHistoryEntity(
                scanId = scan.scanId,
                timestampMillis = now,
                checkType = checkType,
                verdict = newVerdict,
                policyAction = newAction,
                riskScore = newScore,
                driftSummary = diff.summary,
                detailsJson = json.encodeToString(diff),
            )
        )

        val role = preferencesFlow.first().policy.role
        appendAuditEntry(
            actorRole = role,
            action = "N13_$newToctouStatus",
            targetObject = scan.scanId.take(12),
            details = "${diff.summary.take(120)}",
        )

        val allowedToOpen = !diff.hasDrift && !diff.timedOutOrFailed
        return OpenGateOutcome(
            diff = diff,
            allowedToOpen = allowedToOpen,
            updatedVerdict = newVerdict,
            updatedAction = newAction,
        )
    }

    suspend fun recordOverride(
        scanId: String,
        role: String,
        justification: String,
        ttlMillis: Long = 15 * 60 * 1000L,
    ) {
        val now = System.currentTimeMillis()
        val expiresAt = now + ttlMillis
        scanDao.recordOverride(scanId, role, justification, expiresAt)
        val scan = scanDao.getScanById(scanId)
        verdictHistoryDao.insertHistory(
            VerdictHistoryEntity(
                scanId = scanId,
                timestampMillis = now,
                checkType = "OVERRIDE",
                verdict = scan?.verdict ?: Verdict.HIGHLY_MALICIOUS.name,
                policyAction = PolicyAction.ALLOW.name,
                riskScore = scan?.riskScore ?: 0,
                driftSummary = "Time-limited override by $role (expires in ${ttlMillis / 60000L}m): ${justification.take(80)}",
            )
        )
        appendAuditEntry(
            actorRole = role,
            action = "POLICY_OVERRIDE",
            targetObject = scanId.take(12),
            details = "expiresAt=$expiresAt justification=${justification.take(100)}",
        )
    }

    fun isOverrideCurrentlyValid(scan: ScanEntity, nowMillis: Long = System.currentTimeMillis()): Boolean {
        if (scan.overriddenByRole.isNullOrBlank()) return false
        val exp = scan.overrideExpiresAtMillis ?: return false
        return nowMillis <= exp
    }

    suspend fun recordStickerLocationReport(scanId: String, locationNote: String) {
        scanDao.recordLocationReport(scanId, locationNote)
        val role = preferencesFlow.first().policy.role
        appendAuditEntry(
            actorRole = role,
            action = "REPORT_QR_LOCATION",
            targetObject = scanId.take(12),
            details = "location=${locationNote.take(120)}",
        )
    }

    suspend fun addListEntry(listType: String, pattern: String, note: String) {
        val clean = pattern.trim().lowercase()
        if (clean.isEmpty()) return
        listEntryDao.insertEntry(
            ListEntryEntity(
                listType = listType,
                pattern = clean,
                note = note.trim().ifEmpty { "User rule" },
                createdAtMillis = System.currentTimeMillis(),
            )
        )
        val role = preferencesFlow.first().policy.role
        appendAuditEntry(
            actorRole = role,
            action = "LIST_ADD_$listType",
            targetObject = clean,
            details = "Added $clean to $listType",
        )
    }

    suspend fun removeListEntry(entry: ListEntryEntity) {
        listEntryDao.deleteEntry(entry.id)
        val role = preferencesFlow.first().policy.role
        appendAuditEntry(
            actorRole = role,
            action = "LIST_REMOVE_${entry.listType}",
            targetObject = entry.pattern,
            details = "Removed ${entry.pattern}",
        )
    }

    suspend fun updatePolicy(policy: PolicySettings) {
        preferencesRepository.updatePolicy(policy)
        appendAuditEntry(
            actorRole = policy.role,
            action = "POLICY_UPDATE",
            targetObject = policy.policyVersion,
            details = "strict=${policy.strictMode} nonHttps=${policy.blockNonHttps} shorteners=${policy.blockShorteners} kiosk=${policy.kioskAllowlistOnly} offline=${policy.privacyLocalOnly}",
        )
    }

    suspend fun verifyAuditChain(): AuditVerificationResult {
        val entriesAsc = auditDao.getAllAuditLogsAsc()
        val latestCheckpoint = auditCheckpointDao.getLatestCheckpoint()
        return CryptoAuditManager.verifyChain(entriesAsc, latestCheckpoint)
    }

    suspend fun simulatePolicy(candidate: PolicySettings): List<PolicySimDiff> {
        val scans = scanDao.observeAllScans().first()
        val allowPatterns = listEntryDao.getPatternsByType("ALLOW")
        val blockPatterns = listEntryDao.getPatternsByType("BLOCK")
        return scans.mapNotNull { scan ->
            val sim = DetectionEngine.analyze(
                DetectionInput(
                    rawPayload = scan.rawPayloadRedacted,
                    source = runCatching { ScanSource.valueOf(scan.source) }.getOrDefault(ScanSource.PASTE),
                    detectedCodeCount = scan.detectedCodeCount,
                    userReportedSticker = scan.userReportedSticker,
                    isDemo = scan.isDemo,
                    policy = candidate,
                    allowlistPatterns = allowPatterns,
                    blocklistPatterns = blockPatterns,
                )
            )
            if (sim.verdict.name != scan.verdict || sim.policyAction.name != scan.policyAction) {
                PolicySimDiff(
                    scanId = scan.scanId,
                    defangedDisplay = scan.defangedDisplay,
                    oldVerdict = scan.verdict,
                    newVerdict = sim.verdict.name,
                    oldAction = scan.policyAction,
                    newAction = sim.policyAction.name,
                )
            } else {
                null
            }
        }
    }

    suspend fun saveTrustedSpot(
        scan: ScanEntity,
        name: String,
        coarseLat: Double?,
        coarseLon: Double?,
    ): TrustedSpotEntity {
        val prefs = preferencesFlow.first()
        val domainKey = TrustedSpotMatcher.extractDomainKey(scan)
        val fingerprint = TrustedSpotMatcher.computeAddressFingerprint(scan)
        val spot = TrustedSpotEntity(
            spotId = UUID.randomUUID().toString(),
            name = name.trim(),
            registrableDomain = domainKey,
            addressFingerprint = fingerprint,
            expectedDisplay = scan.defangedDisplay,
            coarseLat = coarseLat?.let { TrustedSpotMatcher.roundTo100Meters(it) },
            coarseLon = coarseLon?.let { TrustedSpotMatcher.roundTo100Meters(it) },
            createdAtMillis = System.currentTimeMillis(),
        )
        trustedSpotDao.insertSpot(spot)
        appendAuditEntry(
            actorRole = prefs.policy.role,
            action = "TRUSTED_SPOT_SAVED",
            targetObject = spot.spotId.take(12),
            details = "name=${spot.name} domain=${spot.registrableDomain} hasArea=${spot.coarseLat != null}",
        )
        return spot
    }

    suspend fun deleteTrustedSpot(spotId: String, spotName: String) {
        val prefs = preferencesFlow.first()
        trustedSpotDao.deleteSpot(spotId)
        appendAuditEntry(
            actorRole = prefs.policy.role,
            action = "TRUSTED_SPOT_DELETED",
            targetObject = spotId.take(12),
            details = "Deleted trusted spot: $spotName",
        )
    }

    suspend fun getAllTrustedSpots(): List<TrustedSpotEntity> = trustedSpotDao.getAllSpots()

    suspend fun deleteAllUserData() {
        scanDao.clearAllScans()
        verdictHistoryDao.clearAllHistory()
        trustedSpotDao.clearAllSpots()
        auditDao.clearAuditLogs()
        auditCheckpointDao.clearCheckpoints()
        appendAuditEntry(
            actorRole = "USER",
            action = "DATA_PURGE",
            targetObject = "local_db",
            details = "All scan history, trusted spots & checkpoints purged; fresh genesis chain initialized",
        )
    }

    private suspend fun appendAuditEntry(
        actorRole: String,
        action: String,
        targetObject: String,
        details: String,
    ) {
        val latest = auditDao.getLatestAuditEntry()
        val prevHash = latest?.entryHash ?: CryptoAuditManager.GENESIS_HASH
        val ts = System.currentTimeMillis()
        val hash = CryptoAuditManager.computeAuditHash(
            prevHash = prevHash,
            timestampMillis = ts,
            actorRole = actorRole,
            action = action,
            targetObject = targetObject,
            details = details,
        )
        val insertedSeq = auditDao.insertAuditEntry(
            AuditEntryEntity(
                timestampMillis = ts,
                actorRole = actorRole,
                action = action,
                targetObject = targetObject,
                details = details,
                prevHash = prevHash,
                entryHash = hash,
            )
        )
        val (kid, ckptSig) = CryptoAuditManager.signCheckpoint(insertedSeq, hash, ts)
        auditCheckpointDao.insertCheckpoint(
            AuditCheckpointEntity(
                seq = insertedSeq,
                entryHash = hash,
                timestampMillis = ts,
                kid = kid,
                signatureHex = ckptSig,
            )
        )
    }

    private fun ScanAnalysisResult.toEntity(scanSnapshot: PageSnapshot?): ScanEntity {
        return ScanEntity(
            scanId = scanId,
            timestampMillis = timestampMillis,
            source = source.name,
            payloadType = parsed.payloadType.label,
            rawPayloadRedacted = parsed.redactedPayload,
            normalizedUrl = parsed.normalizedUrl,
            defangedDisplay = parsed.defangedDisplay,
            host = parsed.host,
            registrableDomain = parsed.registrableDomain,
            payloadSha256 = payloadSha256,
            riskScore = riskScore,
            confidence = confidence,
            verdict = verdict.name,
            policyAction = policyAction.name,
            hardRuleTriggered = hardRuleTriggered,
            incompleteAnalysis = incompleteAnalysis,
            corroboratingFamilies = corroboratingFamilies,
            familyScoresJson = json.encodeToString(familyScores),
            findingsJson = json.encodeToString(findings),
            attackChainJson = json.encodeToString(attackChain),
            confusableSpansJson = json.encodeToString(parsed.confusableSpans),
            detectedCodeCount = detectedCodeCount,
            userReportedSticker = userReportedSticker,
            isDemo = isDemo,
            authenticityJson = json.encodeToString(authenticity),
            scanSnapshotJson = scanSnapshot?.let { json.encodeToString(it) },
            calibrationMode = calibrationMode,
            modelVersion = modelVersion,
            ruleVersion = ruleVersion,
            policyVersion = policyVersion,
            analysisLatencyMs = analysisLatencyMs,
            isPreliminary = isPreliminary,
        )
    }

    fun decodeFindings(scan: ScanEntity): List<DetectorFinding> =
        runCatching { json.decodeFromString<List<DetectorFinding>>(scan.findingsJson) }.getOrDefault(emptyList())

    fun decodeFamilyScores(scan: ScanEntity): List<FamilyScore> =
        runCatching { json.decodeFromString<List<FamilyScore>>(scan.familyScoresJson) }.getOrDefault(emptyList())

    fun decodeAttackChain(scan: ScanEntity): List<AttackChainStep> =
        runCatching { json.decodeFromString<List<AttackChainStep>>(scan.attackChainJson) }.getOrDefault(emptyList())

    fun decodeConfusables(scan: ScanEntity): List<ConfusableSpan> =
        runCatching { json.decodeFromString<List<ConfusableSpan>>(scan.confusableSpansJson) }.getOrDefault(emptyList())

    fun decodeAuthenticity(scan: ScanEntity): AuthenticityResult =
        runCatching { json.decodeFromString<AuthenticityResult>(scan.authenticityJson) }.getOrDefault(AuthenticityResult())
}
