package com.example.detection

import kotlin.math.max
import kotlin.math.min

data class DetectorTermMath(
    val id: String,
    val title: String,
    val score: Double,
    val confidence: Double,
    val contribution: Double, // clamp(score * confidence, 0, 0.99)
)

data class FamilyNoisyOrMath(
    val familyCode: String,
    val familyTitle: String,
    val weight: Double,
    val status: String,
    val terms: List<DetectorTermMath>,
    val noisyOrProbability: Double, // 1 - Π(1 - c_i)
    val weightedContribution: Double, // weight * noisyOrProbability
)

data class ScoreDerivation(
    val activeFamilyCount: Int,
    val enabledFamilyCount: Int,
    val totalWeightUsed: Double,
    val familyBreakdown: List<FamilyNoisyOrMath>,
    val weightedMean: Double,
    val maxFamilyProb: Double,
    val maxFamilyTitle: String,
    val corroborationBoost: Double,
    val baseFusedProb: Double,
    val finalProb: Double,
    val computedRiskScore: Int,
    val confidenceScore: Double,
    val modifierSteps: List<String>,
    val verdictRuleExplanation: String,
)

/**
 * Reconstructs the exact backend mathematical derivation (Noisy-OR per family,
 * normalized weighted sum, corroboration boost, hard-rule/allowlist/N12 modifiers,
 * and final verdict decision rule) so every score shown in QRShield is 100% transparent
 * and verifiable against DetectionEngine.
 */
object ScoreDerivationBuilder {

    fun derive(
        findings: List<DetectorFinding>,
        familyScores: List<FamilyScore>,
        hardRuleTriggered: String?,
        authenticityStatus: String,
        incompleteAnalysis: Boolean,
        recordedRiskScore: Int,
        recordedVerdict: String,
    ): ScoreDerivation {
        val orderedFamilies = EvidenceFamily.entries
        val scoreMap = familyScores.associateBy { it.family }

        val breakdown = orderedFamilies.map { fam ->
            val famScore = scoreMap[fam.name]
            val famFindings = findings.filter { it.family == fam.name }
            val activePositive = famFindings.filter {
                it.status != DetectorStatus.DISABLED.name && it.score > 0.0
            }
            val terms = activePositive.map { f ->
                val contrib = (f.score * f.confidence).coerceIn(0.0, 0.99)
                DetectorTermMath(
                    id = f.id,
                    title = f.title,
                    score = f.score,
                    confidence = f.confidence,
                    contribution = contrib,
                )
            }
            val computedNoisyOr = if (terms.isEmpty()) {
                0.0
            } else {
                var prod = 1.0
                for (t in terms) {
                    prod *= (1.0 - t.contribution)
                }
                (1.0 - prod).coerceIn(0.0, 1.0)
            }
            val probability = famScore?.probability ?: computedNoisyOr
            val status = famScore?.status ?: if (famFindings.any { it.status != DetectorStatus.DISABLED.name }) {
                DetectorStatus.REAL.name
            } else {
                DetectorStatus.DISABLED.name
            }
            FamilyNoisyOrMath(
                familyCode = fam.code,
                familyTitle = fam.title,
                weight = fam.weight,
                status = status,
                terms = terms,
                noisyOrProbability = probability,
                weightedContribution = fam.weight * probability,
            )
        }

        val enabled = breakdown.filter { it.status != DetectorStatus.DISABLED.name }
        val activeFamilies = enabled.filter { it.noisyOrProbability >= 0.35 }
        val totalWeight = enabled.sumOf { it.weight }.coerceAtLeast(0.01)
        val weightedMean = (enabled.sumOf { it.weightedContribution } / totalWeight).coerceIn(0.0, 1.0)
        val maxEntry = enabled.maxByOrNull { it.noisyOrProbability }
        val maxProb = maxEntry?.noisyOrProbability ?: 0.0
        val maxTitle = maxEntry?.familyTitle ?: "None"
        val boost = if (activeFamilies.size >= 2) min(0.28, (activeFamilies.size - 1) * 0.11) else 0.0
        val baseFused = (0.48 * weightedMean + 0.52 * maxProb + boost).coerceIn(0.0, 1.0)

        var current = baseFused
        val modifiers = mutableListOf<String>()
        val hasAllowMatch = findings.any { it.id == "I5_ALLOW" && it.status != DetectorStatus.DISABLED.name }
        if (hardRuleTriggered != null) {
            current = max(current, 0.92)
            modifiers += "Hard rule floor ($hardRuleTriggered): max(P_base, 0.92) -> ${fmt3(current)}"
        } else if (hasAllowMatch) {
            current = min(current, 0.12)
            modifiers += "Local allowlist cap: min(P_base, 0.12) -> ${fmt3(current)}"
        }

        val isQrAuthVerified = authenticityStatus == AuthenticityStatus.A1_VERIFIED.name ||
            authenticityStatus == AuthenticityStatus.A2_VERIFIED_TRUSTED.name
        if (isQrAuthVerified && hardRuleTriggered == null && activeFamilies.size < 2) {
            val before = current
            current = max(0.0, current - 0.08)
            modifiers += "N12 QR-Auth verified adjustment (-0.08 when <2 risk families): ${fmt3(before)} -> ${fmt3(current)}"
        }

        val computedScore = (current * 100.0).toInt().coerceIn(0, 100)
        val nonDisabledFindings = findings.filter { it.status != DetectorStatus.DISABLED.name && it.confidence > 0.0 }
        val confidence = if (nonDisabledFindings.isEmpty()) {
            0.55
        } else {
            val rawAvg = nonDisabledFindings.map { it.confidence }.average()
            val realFraction = enabled.size.toDouble() / EvidenceFamily.entries.size.toDouble()
            (rawAvg * (0.65 + 0.35 * realFraction)).coerceIn(0.35, 0.96)
        }

        val ruleRationale = when {
            hardRuleTriggered != null ->
                "BLOCKED because deterministic hard rule '$hardRuleTriggered' forced P >= 0.92."
            recordedVerdict == Verdict.HIGHLY_MALICIOUS.name ->
                "BLOCKED because RiskScore ($recordedRiskScore) >= 70 across ${activeFamilies.size} corroborating families (or Kiosk allowlist-only mode)."
            incompleteAnalysis ->
                "RISKY (fail-closed) because an analyzer step reported INCOMPLETE_ANALYSIS."
            recordedVerdict == Verdict.RISKY.name && recordedRiskScore >= 30 ->
                "RISKY because fused RiskScore ($recordedRiskScore/100) >= 30 threshold."
            recordedVerdict == Verdict.RISKY.name ->
                "RISKY because single peak family '${maxTitle}' reached P >= 0.55 (${fmt3(maxProb)})."
            else ->
                "SAFE because RiskScore ($recordedRiskScore/100) < 30, peak family P (${fmt3(maxProb)}) < 0.55, and no hard rule fired."
        }

        return ScoreDerivation(
            activeFamilyCount = activeFamilies.size,
            enabledFamilyCount = enabled.size,
            totalWeightUsed = totalWeight,
            familyBreakdown = breakdown,
            weightedMean = weightedMean,
            maxFamilyProb = maxProb,
            maxFamilyTitle = maxTitle,
            corroborationBoost = boost,
            baseFusedProb = baseFused,
            finalProb = current,
            computedRiskScore = computedScore,
            confidenceScore = confidence,
            modifierSteps = modifiers,
            verdictRuleExplanation = ruleRationale,
        )
    }

    private fun fmt3(v: Double): String = "%.3f".format(java.util.Locale.US, v)
}
