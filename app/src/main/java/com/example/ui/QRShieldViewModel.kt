package com.example.ui

import android.app.Application
import android.content.Context
import android.content.pm.ApplicationInfo
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.DemoPayloadCase
import com.example.data.OpenGateOutcome
import com.example.data.PolicySimDiff
import com.example.data.QRShieldRepository
import com.example.data.local.AuditEntryEntity
import com.example.data.local.AuditVerificationResult
import com.example.data.local.ExportedReportFiles
import com.example.data.local.ListEntryEntity
import com.example.data.local.PreferencesRepository
import com.example.data.local.QRShieldDatabase
import com.example.data.local.ReportGenerator
import com.example.data.local.ScanEntity
import com.example.data.local.UserPreferences
import com.example.data.local.VerdictHistoryEntity
import com.example.detection.PolicySettings
import com.example.detection.QrAuthVerifier
import com.example.detection.QrBitmapHelper
import com.example.detection.ScanSource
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

    private val _analysisProgress = MutableStateFlow(AnalysisProgressState())
    val analysisProgress: StateFlow<AnalysisProgressState> = _analysisProgress.asStateFlow()

    private val _toctouChecking = MutableStateFlow(false)
    val toctouChecking: StateFlow<Boolean> = _toctouChecking.asStateFlow()

    private val _auditVerification = MutableStateFlow<AuditVerificationResult?>(null)
    val auditVerification: StateFlow<AuditVerificationResult?> = _auditVerification.asStateFlow()

    private val _policySimDiffs = MutableStateFlow<List<PolicySimDiff>>(emptyList())
    val policySimDiffs: StateFlow<List<PolicySimDiff>> = _policySimDiffs.asStateFlow()

    private val _navigateToScanId = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val navigateToScanId = _navigateToScanId.asSharedFlow()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val toastMessage = _toastMessage.asSharedFlow()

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
        if (isBusyAnalyzing) return
        viewModelScope.launch {
            _analysisProgress.value = AnalysisProgressState(true, 1, "Decoding QR from image (ML Kit + ZXing)...")
            val decoded = QrBitmapHelper.decodeFromUri(context, uri)
            if (decoded.payloads.isEmpty()) {
                _analysisProgress.value = AnalysisProgressState(false, 0, "")
                _toastMessage.tryEmit("No QR code found in the selected image.")
            } else {
                _analysisProgress.value = AnalysisProgressState(false, 0, "")
                if (decoded.payloads.size > 1) {
                    _toastMessage.tryEmit("Warning: ${decoded.payloads.size} QR codes detected in image (${decoded.decoderUsed})")
                }
                analyzePayload(
                    rawPayload = decoded.payloads.first(),
                    source = ScanSource.GALLERY,
                    detectedCodeCount = decoded.payloads.size,
                    userReportedSticker = userReportedSticker,
                    isDemo = false,
                )
            }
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

    fun deleteAllData() {
        viewModelScope.launch {
            repository.deleteAllUserData()
            refreshAuditVerification()
            _toastMessage.tryEmit("All local scans purged; fresh audit chain started.")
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
