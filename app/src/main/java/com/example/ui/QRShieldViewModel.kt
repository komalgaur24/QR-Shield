package com.example.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.DemoPayloadCase
import com.example.data.OpenGateOutcome
import com.example.data.PolicySimDiff
import com.example.data.QRShieldRepository
import com.example.data.local.AuditEntryEntity
import com.example.data.local.AuditVerificationResult
import com.example.data.local.ExportedReportFiles
import com.example.data.local.ListEntryEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.PrivacyExportHelper
import com.example.data.local.QRShieldDatabase
import com.example.data.local.ReportGenerator
import com.example.data.local.ScanEntity
import com.example.data.local.TrustedSpotEntity
import com.example.data.local.UserPreferences
import com.example.data.local.VerdictHistoryEntity
import com.example.detection.DecodedShareCandidate
import com.example.detection.FamilyGuardHelper
import com.example.detection.LiveXRayMetricsTracker
import com.example.detection.LiveXRayTelemetry
import com.example.detection.PolicySettings
import com.example.detection.PosterKeyStoreManager
import com.example.detection.QrAuthVerifier
import com.example.detection.ScanSource
import com.example.detection.ScamQuizItem
import com.example.detection.ShareIntakeHandler
import com.example.detection.SiteVerificationOutcome
import com.example.detection.SpotComparisonResult
import com.example.detection.SpotMatchReason
import com.example.detection.SpotTheScamEngine
import com.example.detection.TrustedSpotMatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AnalysisProgressState(
    val active: Boolean = false,
    val stepIndex: Int = 0,
    val stepLabel: String = "",
)

class QRShieldViewModel(application: Application) : AndroidViewModel(application) {

    private val db = QRShieldDatabase.getInstance(application)
    private val prefsRepo = PreferencesRepository(application)
    val repository = QRShieldRepository(
        scanDao = db.scanDao(),
        auditDao = db.auditDao(),
        auditCheckpointDao = db.auditCheckpointDao(),
        verdictHistoryDao = db.verdictHistoryDao(),
        listEntryDao = db.listEntryDao(),
        trustedSpotDao = db.trustedSpotDao(),
        preferencesRepository = prefsRepo,
    )

    val preferences: StateFlow<UserPreferences> = repository.preferencesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    val scans: StateFlow<List<ScanEntity>> = repository.scansFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val auditLogs: StateFlow<List<AuditEntryEntity>> = repository.auditLogsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val checkpointCount: StateFlow<Int> = repository.checkpointCountFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val listEntries: StateFlow<List<ListEntryEntity>> = repository.listEntriesFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val trustedSpots: StateFlow<List<TrustedSpotEntity>> = repository.trustedSpotsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _activeSpotForScan = MutableStateFlow<TrustedSpotEntity?>(null)
    val activeSpotForScan: StateFlow<TrustedSpotEntity?> = _activeSpotForScan.asStateFlow()

    private val _scanSpotComparisons = MutableStateFlow<Map<String, SpotComparisonResult>>(emptyMap())
    val scanSpotComparisons: StateFlow<Map<String, SpotComparisonResult>> = _scanSpotComparisons.asStateFlow()

    private val _analysisProgress = MutableStateFlow(AnalysisProgressState())
    val analysisProgress: StateFlow<AnalysisProgressState> = _analysisProgress.asStateFlow()

    private val _toctouChecking = MutableStateFlow(false)
    val toctouChecking: StateFlow<Boolean> = _toctouChecking.asStateFlow()

    private val _auditVerification = MutableStateFlow<AuditVerificationResult?>(null)
    val auditVerification: StateFlow<AuditVerificationResult?> = _auditVerification.asStateFlow()

    private val _policySimDiffs = MutableStateFlow<List<PolicySimDiff>>(emptyList())
    val policySimDiffs: StateFlow<List<PolicySimDiff>> = _policySimDiffs.asStateFlow()

    private val xRayMetricsTracker = LiveXRayMetricsTracker()
    private val _xRayTelemetry = MutableStateFlow(LiveXRayTelemetry())
    val xRayTelemetry: StateFlow<LiveXRayTelemetry> = _xRayTelemetry.asStateFlow()

    private val _pendingShareBatch = MutableStateFlow<Pair<List<DecodedShareCandidate>, List<String>>?>(null)
    val pendingShareBatch: StateFlow<Pair<List<DecodedShareCandidate>, List<String>>?> = _pendingShareBatch.asStateFlow()

    private val _navigateToScanId = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val navigateToScanId = _navigateToScanId.asSharedFlow()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessage = _toastMessage.asSharedFlow()

    val scamQuizItems: List<ScamQuizItem> by lazy {
        runCatching { SpotTheScamEngine.loadDataset(getApplication()).items }.getOrDefault(emptyList())
    }

    val posterKeyManager: PosterKeyStoreManager by lazy {
        PosterKeyStoreManager(getApplication())
    }

    private var isBusyAnalyzing = false

    init {
        viewModelScope.launch {
            repository.ensureSeededDefaults()
            refreshAuditVerification()
        }
    }

    fun observeScan(scanId: String): Flow<ScanEntity?> = repository.observeScan(scanId)

    fun observeVerdictHistory(scanId: String): Flow<List<VerdictHistoryEntity>> =
        repository.observeVerdictHistory(scanId)

    fun toggleTheme() {
        viewModelScope.launch {
            prefsRepo.setDarkTheme(!preferences.value.isObsidianDark)
        }
    }

    fun setReducedMotion(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setReducedMotion(enabled) }
    }

    fun setHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setHapticsEnabled(enabled) }
    }

    fun saveElderPin(pin: String) {
        if (!FamilyGuardHelper.isValidPinFormat(pin)) {
            _toastMessage.tryEmit(getApplication<Application>().getString(R.string.family_pin_invalid))
            return
        }
        val salt = FamilyGuardHelper.generateSaltHex()
        val hash = FamilyGuardHelper.hashPin(pin, salt)
        viewModelScope.launch {
            prefsRepo.setElderPin(hash, salt)
            _toastMessage.tryEmit(getApplication<Application>().getString(R.string.family_pin_saved_toast))
        }
    }

    fun verifyElderPin(pin: String): Boolean {
        val prefs = preferences.value
        return FamilyGuardHelper.verifyPin(pin, prefs.elderPinSalt, prefs.elderPinHash)
    }

    fun setElderModeEnabled(enabled: Boolean, kioskAllowlistOnly: Boolean? = null) {
        viewModelScope.launch {
            prefsRepo.setElderModeEnabled(enabled)
            if (enabled) {
                val currentPolicy = preferences.value.policy
                prefsRepo.updatePolicy(
                    currentPolicy.copy(
                        strictMode = true,
                        blockShorteners = true,
                        kioskAllowlistOnly = kioskAllowlistOnly ?: currentPolicy.kioskAllowlistOnly,
                    )
                )
            }
        }
    }

    fun setGuardianKioskPreset(enabled: Boolean) {
        viewModelScope.launch {
            val currentPolicy = preferences.value.policy
            prefsRepo.updatePolicy(currentPolicy.copy(kioskAllowlistOnly = enabled))
        }
    }

    fun setElderAutoReadAloud(enabled: Boolean) {
        viewModelScope.launch {
            prefsRepo.setElderAutoReadAloud(enabled)
        }
    }

    fun setVoiceLanguageCode(code: String) {
        viewModelScope.launch {
            prefsRepo.setVoiceLanguageCode(code)
        }
    }

    fun recordScamRoundResult(
        isCorrect: Boolean,
        spottedLookalike: Boolean,
        spottedAtTrick: Boolean,
        solvedHardCase: Boolean,
        sessionCompleted: Boolean,
    ) {
        viewModelScope.launch {
            prefsRepo.recordScamGameRound(
                isCorrect = isCorrect,
                spottedLookalike = spottedLookalike,
                spottedAtTrick = spottedAtTrick,
                solvedHardCase = solvedHardCase,
                sessionCompleted = sessionCompleted,
            )
        }
    }

    fun recordXRayFrame(
        durationMs: Long,
        timestampMs: Long,
        decodedCount: Int,
        passSummary: String,
    ) {
        _xRayTelemetry.value = xRayMetricsTracker.recordFrame(
            durationMs = durationMs,
            timestampMs = timestampMs,
            decodedCount = decodedCount,
            passSummary = passSummary,
        )
    }

    fun updatePolicy(policy: PolicySettings) {
        viewModelScope.launch {
            repository.updatePolicy(policy)
            refreshAuditVerification()
            _toastMessage.tryEmit("Policy ${policy.policyVersion} updated (${policy.role})")
        }
    }

    fun runPolicySimulation(candidate: PolicySettings) {
        viewModelScope.launch {
            _policySimDiffs.value = repository.simulatePolicy(candidate)
        }
    }

    fun analyzePayload(
        rawPayload: String,
        source: ScanSource,
        detectedCodeCount: Int = 1,
        userReportedSticker: Boolean = false,
        isDemo: Boolean = (source == ScanSource.DEMO_LAB),
    ) {
        if (isBusyAnalyzing) return
        val clean = rawPayload.trim()
        if (clean.isEmpty()) {
            _toastMessage.tryEmit("QR payload was empty.")
            return
        }
        isBusyAnalyzing = true
        viewModelScope.launch {
            try {
                val steps = listOf(
                    "Decoding & Normalizing (RFC 3986 / IDNA / N12)",
                    "Running 10-Family Lexical & QR-Native Checks",
                    "Evaluating Lists, Homographs & Capability Status",
                    "Computing Rule-Based Noisy-OR Score & Verdict",
                )
                val reduced = preferences.value.reducedMotion
                steps.forEachIndexed { idx, label ->
                    _analysisProgress.value = AnalysisProgressState(true, idx + 1, label)
                    delay(if (reduced) 40L else 120L)
                }

                val (postureRisky, postureReason) = checkDevicePosture(getApplication())
                val saved = repository.scanAndPersist(
                    rawPayload = clean,
                    source = source,
                    detectedCodeCount = detectedCodeCount,
                    userReportedSticker = userReportedSticker,
                    isDemo = isDemo,
                    devicePostureRisky = postureRisky,
                    devicePostureReason = postureReason,
                )
                evaluateSpotForScan(saved)
                refreshAuditVerification()
                _analysisProgress.value = AnalysisProgressState(false, 0, "")
                _navigateToScanId.tryEmit(saved.scanId)
            } finally {
                _analysisProgress.value = AnalysisProgressState(false, 0, "")
                isBusyAnalyzing = false
            }
        }
    }

    fun analyzeDemoCase(demo: DemoPayloadCase) {
        if (demo.demoSignedIssuerHost != null && demo.demoSignedJwkSet != null) {
            QrAuthVerifier.cacheIssuerKeys(demo.demoSignedIssuerHost, demo.demoSignedJwkSet)
        }
        analyzePayload(
            rawPayload = demo.payload,
            source = ScanSource.DEMO_LAB,
            detectedCodeCount = demo.detectedCodeCount,
            userReportedSticker = demo.isStickerSimulation,
            isDemo = true,
        )
    }

    fun analyzePickedImageUri(context: Context, uri: Uri, userReportedSticker: Boolean) {
        analyzePickedImageUris(context, listOf(uri), userReportedSticker)
    }

    fun analyzePickedImageUris(context: Context, uris: List<Uri>, userReportedSticker: Boolean) {
        if (isBusyAnalyzing || uris.isEmpty()) return
        viewModelScope.launch {
            _analysisProgress.value = AnalysisProgressState(true, 1, "Decoding QR from image(s) (Multi-Pass ML Kit + ZXing)...")
            val currentList = listEntries.value
            val outcome = ShareIntakeHandler.decodeImageBatch(
                context = context,
                uris = uris,
                source = ScanSource.GALLERY,
                policy = preferences.value.policy,
                allowlistPatterns = currentList.filter { it.listType == "ALLOW" }.map { it.pattern },
                blocklistPatterns = currentList.filter { it.listType == "BLOCK" }.map { it.pattern },
            )
            _analysisProgress.value = AnalysisProgressState(false, 0, "")
            processShareOutcome(outcome, userReportedSticker)
        }
    }

    fun handleIncomingShareIntent(context: Context, intent: Intent) {
        viewModelScope.launch {
            _analysisProgress.value = AnalysisProgressState(true, 1, "Inspecting shared content safely...")
            val currentList = listEntries.value
            val outcome = ShareIntakeHandler.handleIncomingShareIntent(
                context = context,
                intent = intent,
                policy = preferences.value.policy,
                allowlistPatterns = currentList.filter { it.listType == "ALLOW" }.map { it.pattern },
                blocklistPatterns = currentList.filter { it.listType == "BLOCK" }.map { it.pattern },
            )
            _analysisProgress.value = AnalysisProgressState(false, 0, "")
            processShareOutcome(outcome, userReportedSticker = false)
        }
    }

    fun inspectClipboardOnUserTap(context: Context) {
        val (text, error) = ShareIntakeHandler.readClipboardOnUserTap(context)
        when {
            error != null -> _toastMessage.tryEmit(context.getString(R.string.clipboard_read_denied))
            text.isNullOrBlank() -> _toastMessage.tryEmit(context.getString(R.string.clipboard_empty_toast))
            else -> analyzePayload(
                rawPayload = text,
                source = ScanSource.CLIPBOARD,
                detectedCodeCount = 1,
                userReportedSticker = false,
                isDemo = false,
            )
        }
    }

    fun selectShareCandidate(candidate: DecodedShareCandidate) {
        _pendingShareBatch.value = null
        analyzePayload(
            rawPayload = candidate.rawPayload,
            source = candidate.source,
            detectedCodeCount = candidate.detectedCountInSource,
            userReportedSticker = candidate.detectedCountInSource > 1,
            isDemo = false,
        )
    }

    fun dismissPendingShareBatch() {
        _pendingShareBatch.value = null
    }

    private fun processShareOutcome(outcome: com.example.detection.ShareIntakeOutcome, userReportedSticker: Boolean) {
        if (outcome.candidates.isEmpty()) {
            _toastMessage.tryEmit(outcome.errorMessage ?: "No QR code found in the selected image.")
            return
        }
        if (outcome.candidates.size == 1) {
            val single = outcome.candidates.first()
            outcome.notices.firstOrNull()?.let { _toastMessage.tryEmit(it) }
            analyzePayload(
                rawPayload = single.rawPayload,
                source = single.source,
                detectedCodeCount = single.detectedCountInSource,
                userReportedSticker = userReportedSticker,
                isDemo = false,
            )
        } else {
            _pendingShareBatch.value = outcome.candidates to outcome.notices
        }
    }

    fun runToctouCheck(
        scan: ScanEntity,
        checkType: String = "OPEN_TIME_N13",
        onComplete: (OpenGateOutcome) -> Unit,
    ) {
        if (_toctouChecking.value) return
        _toctouChecking.value = true
        viewModelScope.launch {
            try {
                val outcome = repository.runOpenTimeToctouCheck(scan = scan, checkType = checkType)
                refreshAuditVerification()
                onComplete(outcome)
            } finally {
                _toctouChecking.value = false
            }
        }
    }

    fun recordOverride(scanId: String, justification: String, onComplete: () -> Unit) {
        viewModelScope.launch {
            val role = preferences.value.policy.role
            repository.recordOverride(scanId, role, justification)
            refreshAuditVerification()
            _toastMessage.tryEmit("Time-limited 15m override logged to audit chain.")
            onComplete()
        }
    }

    fun reportStickerLocation(scanId: String, locationNote: String) {
        viewModelScope.launch {
            repository.recordStickerLocationReport(scanId, locationNote)
            refreshAuditVerification()
            _toastMessage.tryEmit("QR location report saved to audit log.")
        }
    }

    fun addListEntry(listType: String, pattern: String, note: String) {
        viewModelScope.launch {
            repository.addListEntry(listType, pattern, note)
            refreshAuditVerification()
            _toastMessage.tryEmit("Added '$pattern' to $listType list.")
        }
    }

    fun removeListEntry(entry: ListEntryEntity) {
        viewModelScope.launch {
            repository.removeListEntry(entry)
            refreshAuditVerification()
        }
    }

    fun refreshAuditVerification() {
        viewModelScope.launch {
            _auditVerification.value = repository.verifyAuditChain()
        }
    }

    fun generateReport(context: Context, scan: ScanEntity, onReady: (ExportedReportFiles) -> Unit) {
        viewModelScope.launch {
            val history = withContext(Dispatchers.IO) { repository.getVerdictHistoryAsc(scan.scanId) }
            val files = withContext(Dispatchers.IO) { ReportGenerator.generateAndSign(context, scan, history) }
            onReady(files)
        }
    }

    fun selectActiveSpotForScan(spot: TrustedSpotEntity?) {
        _activeSpotForScan.value = spot
    }

    fun saveTrustedSpot(
        scan: ScanEntity,
        name: String,
        coarseLat: Double?,
        coarseLon: Double?,
    ) {
        viewModelScope.launch {
            val savedSpot = repository.saveTrustedSpot(scan, name, coarseLat, coarseLon)
            val comp = TrustedSpotMatcher.compareScanAgainstSpot(
                scan = scan,
                spot = savedSpot,
                matchReason = SpotMatchReason.USER_SELECTED,
            )
            _scanSpotComparisons.value = _scanSpotComparisons.value + (scan.scanId to comp)
            refreshAuditVerification()
            _toastMessage.tryEmit("Trusted spot \"${savedSpot.name}\" saved on device.")
        }
    }

    fun deleteTrustedSpot(spot: TrustedSpotEntity) {
        viewModelScope.launch {
            if (_activeSpotForScan.value?.spotId == spot.spotId) {
                _activeSpotForScan.value = null
            }
            repository.deleteTrustedSpot(spot.spotId, spot.name)
            refreshAuditVerification()
            _toastMessage.tryEmit("Deleted trusted spot \"${spot.name}\".")
        }
    }

    fun compareScanWithSpot(scan: ScanEntity, spot: TrustedSpotEntity) {
        val comp = TrustedSpotMatcher.compareScanAgainstSpot(
            scan = scan,
            spot = spot,
            matchReason = SpotMatchReason.USER_SELECTED,
        )
        _scanSpotComparisons.value = _scanSpotComparisons.value + (scan.scanId to comp)
    }

    private suspend fun evaluateSpotForScan(saved: ScanEntity) {
        val manualSpot = _activeSpotForScan.value
        if (manualSpot != null) {
            _activeSpotForScan.value = null
            val comp = TrustedSpotMatcher.compareScanAgainstSpot(
                scan = saved,
                spot = manualSpot,
                matchReason = SpotMatchReason.USER_SELECTED,
            )
            _scanSpotComparisons.value = _scanSpotComparisons.value + (saved.scanId to comp)
            return
        }
        val coords = TrustedSpotMatcher.readCoarseLocationRounded(getApplication()) ?: return
        val spots = repository.getAllTrustedSpots()
        val nearest = TrustedSpotMatcher.findNearestSpot(spots, coords.first, coords.second) ?: return
        val comp = TrustedSpotMatcher.compareScanAgainstSpot(
            scan = saved,
            spot = nearest.first,
            matchReason = SpotMatchReason.NEARBY_COARSE_LOCATION,
            distanceMeters = nearest.second,
        )
        _scanSpotComparisons.value = _scanSpotComparisons.value + (saved.scanId to comp)
    }

    suspend fun verifyPosterSite(domain: String): SiteVerificationOutcome = withContext(Dispatchers.IO) {
        posterKeyManager.verifySiteWellKnown(domain)
    }

    fun exportAllPrivacyData(context: Context, onReady: (Uri) -> Unit) {
        viewModelScope.launch {
            val uri = withContext(Dispatchers.IO) {
                PrivacyExportHelper.exportAllUserData(
                    context = context,
                    preferences = preferences.value,
                    scans = scans.value,
                    spots = trustedSpots.value,
                    lists = listEntries.value,
                    auditEntries = auditLogs.value,
                ).second
            }
            onReady(uri)
        }
    }

    fun deleteAllData() {
        viewModelScope.launch {
            _activeSpotForScan.value = null
            _scanSpotComparisons.value = emptyMap()
            withContext(Dispatchers.IO) {
                posterKeyManager.clearAllVault()
            }
            prefsRepo.clearAllPrivacySensitivePrefs()
            repository.deleteAllUserData()
            refreshAuditVerification()
            _toastMessage.tryEmit("All local scans, spots, PINs & poster keys purged; fresh audit chain started.")
        }
    }

    private fun checkDevicePosture(context: Context): Pair<Boolean, String> {
        val isDebuggable = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val isTestKeys = Build.TAGS?.contains("test-keys") == true
        val isEmulator = Build.FINGERPRINT.startsWith("generic") ||
            Build.FINGERPRINT.contains("emu") ||
            Build.MODEL.contains("Emulator") ||
            Build.MODEL.contains("sdk_gphone")
        val reasons = buildList {
            if (isEmulator) add("Emulator environment")
            if (isTestKeys) add("Test-keys build")
            if (isDebuggable) add("Debuggable app build")
        }
        return reasons.isNotEmpty() to reasons.joinToString(", ")
    }
}
