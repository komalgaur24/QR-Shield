package com.example.detection

import android.content.Context
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.random.Random

@Serializable
data class ScamQuizDataset(
    @SerialName("dataset_label") val datasetLabel: String,
    val version: String,
    val items: List<ScamQuizItem>,
)

@Serializable
data class ScamQuizItem(
    val id: String,
    val difficulty: String,
    val expectedVerdict: String,
    val trickType: String,
    val isHardCase: Boolean = false,
    val expectedFindingIds: List<String> = emptyList(),
    val storyEn: String,
    val storyHi: String,
    val address: String,
)

enum class ScamChoice {
    OPEN,
    BE_CAREFUL,
    DONT_OPEN,
}

enum class QuizDifficulty {
    ALL,
    EASY,
    MEDIUM,
    HARD,
}

enum class TrickDiagramKind {
    SAFE_SHIELD,
    ODD_LOOKING_SAFE,
    LOOKALIKE_LETTERS,
    AT_TRICK,
    BRAND_SUBDOMAIN,
    SHORT_LINK,
    APK_DOWNLOAD,
    UNENCRYPTED_OR_PAYMENT,
}

data class PlainClue(
    val findingId: String,
    val titleEn: String,
    val titleHi: String,
    val detailEn: String,
    val detailHi: String,
)

data class ScamRoundEvaluation(
    val item: ScamQuizItem,
    val userChoice: ScamChoice,
    val engineChoice: ScamChoice,
    val engineVerdict: Verdict,
    val isCorrect: Boolean,
    val analysis: ScanAnalysisResult,
    val clues: List<PlainClue>,
    val diagramKind: TrickDiagramKind,
    val spottedLookalike: Boolean,
    val spottedAtTrick: Boolean,
)

data class ScamBadgeDef(
    val id: String,
    val titleEn: String,
    val titleHi: String,
    val descEn: String,
    val descHi: String,
)

object SpotTheScamEngine {

    const val ROUNDS_PER_SESSION = 5

    private val jsonParser = Json {
        ignoreUnknownKeys = true
    }

    val badges: List<ScamBadgeDef> = listOf(
        ScamBadgeDef(
            id = "first_session",
            titleEn = "First Watch",
            titleHi = "पहला कदम",
            descEn = "Finished your first 5-round Spot the Scam session.",
            descHi = "5 सवालों का पहला सत्र पूरा किया।",
        ),
        ScamBadgeDef(
            id = "lookalike_spotter",
            titleEn = "Look-alike Spotter",
            titleHi = "नकली अक्षर पहचान",
            descEn = "Caught 3 look-alike letter or typo brand traps.",
            descHi = "3 बार मिलते-जुलते अक्षर या गलत वर्तनी का जाल पकड़ा।",
        ),
        ScamBadgeDef(
            id = "at_trick_catcher",
            titleEn = "'@' Trick Catcher",
            titleHi = "'@' चाल पकड़",
            descEn = "Caught a fake website hiding after an '@' sign.",
            descHi = "'@' चिह्न के पीछे छिपी नकली वेबसाइट को पकड़ा।",
        ),
        ScamBadgeDef(
            id = "streak_5",
            titleEn = "5-in-a-Row",
            titleHi = "लगातार 5 सही",
            descEn = "Called 5 QR addresses accurately in a row.",
            descHi = "लगातार 5 QR पतों की सही पहचान की।",
        ),
        ScamBadgeDef(
            id = "hard_case_pro",
            titleEn = "Sharp Eye",
            titleHi = "तेज़ नज़र",
            descEn = "Solved 3 hard cases where safe sites look odd or scams look ordinary.",
            descHi = "3 कठिन मामले सुलझाए (अजीब सुरक्षित साइट या साधारण दिखने वाला स्कैम)।",
        ),
    )

    fun loadDataset(context: Context): ScamQuizDataset {
        val text = context.assets.open("spot_the_scam_items.json")
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        return parseDatasetJson(text)
    }

    fun parseDatasetJson(rawJson: String): ScamQuizDataset {
        return jsonParser.decodeFromString(ScamQuizDataset.serializer(), rawJson)
    }

    fun selectSessionItems(
        allItems: List<ScamQuizItem>,
        difficulty: QuizDifficulty,
        seed: Long = System.currentTimeMillis(),
    ): List<ScamQuizItem> {
        val pool = when (difficulty) {
            QuizDifficulty.ALL -> allItems
            QuizDifficulty.EASY -> allItems.filter { it.difficulty == "EASY" }
            QuizDifficulty.MEDIUM -> allItems.filter { it.difficulty == "MEDIUM" }
            QuizDifficulty.HARD -> allItems.filter { it.difficulty == "HARD" }
        }.ifEmpty { allItems }

        val rng = Random(seed)
        val safePool = pool.filter { it.expectedVerdict == Verdict.SAFE.name }.shuffled(rng)
        val riskyPool = pool.filter { it.expectedVerdict == Verdict.RISKY.name }.shuffled(rng)
        val blockedPool = pool.filter { it.expectedVerdict == Verdict.HIGHLY_MALICIOUS.name }.shuffled(rng)

        val picked = mutableListOf<ScamQuizItem>()
        // Ensure a genuine mix of Safe, Risky, and Blocked in every 5-round set when available
        safePool.take(2).forEach { picked.add(it) }
        riskyPool.take(1).forEach { picked.add(it) }
        blockedPool.take(2).forEach { picked.add(it) }

        val remaining = (pool - picked.toSet()).shuffled(rng)
        while (picked.size < ROUNDS_PER_SESSION && remaining.isNotEmpty()) {
            val next = remaining.firstOrNull { it !in picked } ?: break
            picked.add(next)
        }
        return picked.take(ROUNDS_PER_SESSION).shuffled(rng)
    }

    fun verdictToChoice(verdict: Verdict): ScamChoice {
        return when (verdict) {
            Verdict.SAFE -> ScamChoice.OPEN
            Verdict.RISKY -> ScamChoice.BE_CAREFUL
            Verdict.HIGHLY_MALICIOUS -> ScamChoice.DONT_OPEN
        }
    }

    fun evaluateRound(
        item: ScamQuizItem,
        userChoice: ScamChoice,
    ): ScamRoundEvaluation {
        val analysis = DetectionEngine.analyze(
            DetectionInput(
                rawPayload = item.address,
                source = ScanSource.DEMO_LAB,
                detectedCodeCount = 1,
                userReportedSticker = false,
                isDemo = true,
                policy = PolicySettings(
                    role = UserRole.USER.name,
                    strictMode = false,
                    blockShorteners = false,
                    kioskAllowlistOnly = false,
                ),
            )
        )
        val engineChoice = verdictToChoice(analysis.verdict)
        val isCorrect = userChoice == engineChoice

        val activeFindings = analysis.findings.filter {
            it.status != DetectorStatus.DISABLED.name && it.score > 0.0
        }

        // On SAFE items omit ambient weak D5/D8 history noise so the plain explanation stays focused
        // on why the site is safe (or why it looked odd via L1 if long).
        val visibleFindings = if (analysis.verdict == Verdict.SAFE) {
            activeFindings.filterNot { it.id == "D5" || it.id == "D8" }
        } else {
            activeFindings.filterNot { (it.id == "D5" || it.id == "D8") && activeFindings.any { other -> other.id !in setOf("D5", "D8") } }
        }

        val clues = visibleFindings.map { finding ->
            findingToPlainClue(finding, analysis.parsed)
        }.ifEmpty {
            listOf(
                PlainClue(
                    findingId = "CLEAN",
                    titleEn = "No scam tricks detected",
                    titleHi = "कोई धोखाधड़ी चाल नहीं मिली",
                    detailEn = if (analysis.parsed.registrableDomain.isNotEmpty()) {
                        "Address points cleanly to '${analysis.parsed.registrableDomain}' with HTTPS and no deceptive tricks."
                    } else {
                        "No risky links, impersonated brands, or dangerous downloads were found."
                    },
                    detailHi = if (analysis.parsed.registrableDomain.isNotEmpty()) {
                        "यह पता सुरक्षित HTTPS के साथ सीधे '${analysis.parsed.registrableDomain}' पर जाता है।"
                    } else {
                        "इसमें कोई नकली नाम, छोटा लिंक या खतरनाक डाउनलोड नहीं मिला।"
                    },
                )
            )
        }

        val ids = activeFindings.map { it.id }.toSet()
        val diagramKind = selectDiagramKind(ids, analysis.verdict, item.isHardCase)

        return ScamRoundEvaluation(
            item = item,
            userChoice = userChoice,
            engineChoice = engineChoice,
            engineVerdict = analysis.verdict,
            isCorrect = isCorrect,
            analysis = analysis,
            clues = clues,
            diagramKind = diagramKind,
            spottedLookalike = "L11" in ids || "L12" in ids,
            spottedAtTrick = "L3" in ids,
        )
    }

    fun selectDiagramKind(
        findingIds: Set<String>,
        verdict: Verdict,
        isHardCase: Boolean,
    ): TrickDiagramKind {
        return when {
            "L11" in findingIds || "L12" in findingIds -> TrickDiagramKind.LOOKALIKE_LETTERS
            "L3" in findingIds -> TrickDiagramKind.AT_TRICK
            "L10" in findingIds -> TrickDiagramKind.BRAND_SUBDOMAIN
            "C14" in findingIds || "Q1" in findingIds -> TrickDiagramKind.APK_DOWNLOAD
            "L13" in findingIds -> TrickDiagramKind.SHORT_LINK
            verdict != Verdict.SAFE -> TrickDiagramKind.UNENCRYPTED_OR_PAYMENT
            isHardCase -> TrickDiagramKind.ODD_LOOKING_SAFE
            else -> TrickDiagramKind.SAFE_SHIELD
        }
    }

    fun findingToPlainClue(finding: DetectorFinding, parsed: ParsedPayload): PlainClue {
        val realDomain = parsed.registrableDomain.ifEmpty { parsed.host.ifEmpty { "this site" } }
        return when (finding.id) {
            "L11" -> PlainClue(
                findingId = finding.id,
                titleEn = "Look-alike letters",
                titleHi = "मिलते-जुलते नकली अक्षर",
                detailEn = "Some letters look like normal English letters but come from another alphabet (${finding.evidence}).",
                detailHi = "कुछ अक्षर अंग्रेज़ी जैसे दिखते हैं पर असल में दूसरी लिपि से हैं (${finding.evidence})।",
            )
            "L12" -> PlainClue(
                findingId = finding.id,
                titleEn = "Spelling look-alike trap",
                titleHi = "मिलती-जुलती गलत वर्तनी",
                detailEn = "The domain '$realDomain' tweaks a known brand name using look-alike characters like 0/o, 1/l, or rn/m.",
                detailHi = "'$realDomain' किसी जानी-पहचानी कंपनी के नाम में छोटे बदलाव (जैसे 0/o, 1/l, या rn/m) करके धोखा देता है।",
            )
            "L3" -> PlainClue(
                findingId = finding.id,
                titleEn = "'@' trick",
                titleHi = "'@' चिह्न की चाल",
                detailEn = "Anything before '@' is ignored as a decoy; your phone actually opens '$realDomain' on the right.",
                detailHi = "'@' से पहले लिखा नाम केवल छलावा है; आपका फ़ोन असल में दाईं ओर वाली साइट '$realDomain' खोलेगा।",
            )
            "L10" -> PlainClue(
                findingId = finding.id,
                titleEn = "Brand in subdomain",
                titleHi = "सबडोमेन में ब्रांड का नाम",
                detailEn = "A familiar brand sits at the front, while the true owner at the end is '$realDomain'.",
                detailHi = "आगे भरोसेमंद ब्रांड लिखा है, पर अंत में असली मालिक '$realDomain' है।",
            )
            "L13" -> PlainClue(
                findingId = finding.id,
                titleEn = "Short link",
                titleHi = "छोटा छुपा लिंक",
                detailEn = "A link shortener ($realDomain) hides the real destination until after you tap it.",
                detailHi = "यह छोटा लिंक ($realDomain) टैप करने तक असली वेबसाइट छिपाता है।",
            )
            "C14" -> PlainClue(
                findingId = finding.id,
                titleEn = "APK / app download",
                titleHi = "सीधे APK ऐप डाउनलोड",
                detailEn = "This link tries to download an app installer outside Google Play — a classic banking scam tactic.",
                detailHi = "यह लिंक Play Store के बाहर से सीधे ऐप फाइल डाउनलोड कराता है — यह आम धोखाधड़ी है।",
            )
            "Q1" -> PlainClue(
                findingId = finding.id,
                titleEn = "Executable script command",
                titleHi = "खतरनाक स्क्रिप्ट कमांड",
                detailEn = "The code tries to run script or app commands ('${parsed.scheme}:') instead of opening a normal webpage.",
                detailHi = "यह सामान्य वेबसाइट के बजाय सीधे '${parsed.scheme}:' स्क्रिप्ट कमांड चलाने की कोशिश करता है।",
            )
            "L4" -> PlainClue(
                findingId = finding.id,
                titleEn = "Raw number address",
                titleHi = "सीधा नंबर पता (IP)",
                detailEn = "Uses raw server numbers (${parsed.host}) instead of a verifiable company domain name.",
                detailHi = "इसमें कंपनी के नाम के बजाय सीधे सर्वर नंबर (${parsed.host}) दिए गए हैं।",
            )
            "D4" -> PlainClue(
                findingId = finding.id,
                titleEn = "Free temporary hosting",
                titleHi = "मुफ़्त अस्थायी होस्टिंग",
                detailEn = "Hosted on a disposable free platform ($realDomain) frequently used for short-lived scam pages.",
                detailHi = "यह मुफ़्त अस्थायी साइट ($realDomain) पर बना है जहाँ नकली पेज आसानी से बनाए जाते हैं।",
            )
            "T4" -> PlainClue(
                findingId = finding.id,
                titleEn = "Unencrypted http:// link",
                titleHi = "बिना सुरक्षा वाला http:// लिंक",
                detailEn = "Uses plain 'http://' without HTTPS encryption, leaving anything you type exposed.",
                detailHi = "यह बिना ताला (HTTPS) वाले 'http://' का उपयोग करता है, जिससे जानकारी सुरक्षित नहीं रहती।",
            )
            "L7" -> PlainClue(
                findingId = finding.id,
                titleEn = "Urgent / login lure words",
                titleHi = "जल्दबाज़ी या लॉगिन के शब्द",
                detailEn = "Uses pressure or account keywords (${finding.evidence}) to rush you into entering secrets.",
                detailHi = "इसमें पासवर्ड/KYC जैसे शब्दों (${finding.evidence}) का इस्तेमाल कर जल्दबाज़ी में फँसाया जाता है।",
            )
            "L8" -> PlainClue(
                findingId = finding.id,
                titleEn = "High-abuse domain ending",
                titleHi = "संदिग्ध डोमेन एक्सटेंशन",
                detailEn = "Ends in an extension (${finding.evidence}) heavily abused in disposable scam campaigns.",
                detailHi = "इसका डोमेन अंत (${finding.evidence}) अक्सर नकली अभियान में उपयोग होता है।",
            )
            "Q7" -> PlainClue(
                findingId = finding.id,
                titleEn = "Pre-filled payment request",
                titleHi = "पहले से भरी हुई भुगतान राशि",
                detailEn = "Payment QR pre-fills payee or money amount — scanning to 'receive a prize' actually sends money out.",
                detailHi = "इस भुगतान QR में राशि पहले से भरी है — इनाम पाने के नाम पर पैसे कट सकते हैं।",
            )
            "L1" -> PlainClue(
                findingId = finding.id,
                titleEn = "Long address (not harmful alone)",
                titleHi = "लंबा वेब पता (अकेले खतरनाक नहीं)",
                detailEn = "The address is long because of search or tracking parameters, yet the destination itself shows no phishing tricks.",
                detailHi = "सर्च या ट्रैकिंग पैरामीटर के कारण लिंक लंबा है, लेकिन वेबसाइट के नाम में कोई धोखाधड़ी नहीं मिली।",
            )
            else -> PlainClue(
                findingId = finding.id,
                titleEn = finding.title,
                titleHi = finding.title,
                detailEn = finding.explanation,
                detailHi = finding.explanation,
            )
        }
    }

    fun buildShareScoreCardText(
        sessionCorrect: Int,
        sessionTotal: Int,
        bestStreak: Int,
        unlockedBadgesCount: Int,
        isHindi: Boolean,
    ): String {
        return if (isHindi) {
            buildString {
                appendLine("QRShield · स्कैम पहचान अभ्यास कार्ड")
                appendLine("सत्र स्कोर: $sessionCorrect / $sessionTotal")
                appendLine("सर्वश्रेष्ठ लगातार सही: $bestStreak")
                appendLine("अनलॉक बैज: $unlockedBadgesCount / ${badges.size}")
                append("सिंथेटिक प्रशिक्षण स्कोर — कोई व्यक्तिगत डेटा शामिल नहीं। बैज केवल सीखने के लिए हैं, कोई आधिकारिक प्रमाणपत्र नहीं।")
            }
        } else {
            buildString {
                appendLine("QRShield · Spot the Scam Score Card")
                appendLine("Session Score: $sessionCorrect / $sessionTotal")
                appendLine("Best Streak: $bestStreak in a row")
                appendLine("Badges Unlocked: $unlockedBadgesCount / ${badges.size}")
                append("Synthetic training score — zero personal data included. Badges are for fun & learning only, not an official certification.")
            }
        }
    }
}
