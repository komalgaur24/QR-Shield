package com.example.detection

object ReferenceCatalog {
    val references: Map<Int, ReferenceCitation> = listOf(
        ReferenceCitation(1, "D. Sahoo, C. Liu, S. Hoi, \"Malicious URL Detection using Machine Learning: A Survey,\" arXiv:1701.07179, 2017.", "Lexical & URL ML survey"),
        ReferenceCitation(2, "J. Ma et al., \"Beyond Blacklists: Learning to Detect Malicious Web Sites from Suspicious URLs,\" ACM KDD, 2009.", "Lexical URL features"),
        ReferenceCitation(3, "S. Garera et al., \"A Framework for Detection and Measurement of Phishing Attacks,\" ACM WORM, 2007.", "@ userinfo, IP host, brand in path"),
        ReferenceCitation(4, "Y. Zhang, J. Hong, L. Cranor, \"CANTINA: A Content-Based Approach to Detecting Phishing Web Sites,\" WWW, 2007.", "TF-IDF identity & domain mismatch"),
        ReferenceCitation(5, "G. Xiang et al., \"CANTINA+,\" ACM TISSEC, 2011.", "Form & external-resource phishing cues"),
        ReferenceCitation(7, "S. Sheng et al., \"An Empirical Analysis of Phishing Blacklists,\" CEAS, 2009.", "Blocklist feed lag & coverage gaps"),
        ReferenceCitation(8, "S. Abdelnabi et al., \"VisualPhishNet,\" ACM CCS, 2020.", "Visual phishing similarity"),
        ReferenceCitation(10, "Y. Liu et al., \"PhishIntention,\" USENIX Security, 2022.", "Credential UI + brand impersonation"),
        ReferenceCitation(11, "K. Tian et al., \"Needle in a Haystack: Tracking Down Elite Phishing Domains in the Wild,\" ACM IMC, 2018.", "Typosquatting & combosquatting"),
        ReferenceCitation(12, "T. Holgers et al., \"Cutting through the Confusion: A Measurement Study of Homograph Attacks,\" USENIX ATC, 2006.", "IDN homographs & UTS #39 confusables"),
        ReferenceCitation(13, "A. Kharraz et al., \"Optical Delusions: A Study of Malicious QR Codes in the Wild,\" IEEE/IFIP DSN, 2014.", "Malicious QR payload taxonomy"),
        ReferenceCitation(14, "K. Krombholz et al., \"QR Code Security: A Survey of Attacks and Challenges for Usable Security,\" HCI Int., 2014.", "QR attack vectors & non-URL schemes"),
        ReferenceCitation(15, "T. Vidas et al., \"QRishing: The Susceptibility of Smartphone Users to QR Code Phishing Attacks,\" FCW, 2013.", "Physical QR sticker attacks"),
        ReferenceCitation(16, "A. Dabrowski et al., \"QR Inception: Barcode-in-Barcode Attacks,\" ACM SPSM, 2014.", "Multi-QR & nested barcode attacks"),
        ReferenceCitation(17, "H. Yao, D. Shin, \"Towards Preventing QR Code Based Attacks on Android Phone Using Security Warnings,\" ACM ASIACCS, 2013.", "Android QR warning UX"),
        ReferenceCitation(18, "S. Hao et al., \"PREDATOR,\" ACM CCS, 2016.", "New domain abuse & registration signals"),
        ReferenceCitation(21, "J. Drury, M. Meyer, \"Certified Phishing,\" SOUPS, 2019.", "TLS certs on phishing sites"),
        ReferenceCitation(22, "L. Invernizzi et al., \"Cloak of Visibility,\" IEEE S&P, 2016.", "Cloaking detection"),
        ReferenceCitation(24, "A. Oest et al., \"Sunrise to Sunset,\" USENIX Security, 2020.", "Abused hosting & feed lag"),
        ReferenceCitation(25, "R. Dhamija, J. D. Tygar, M. Hearst, \"Why Phishing Works,\" ACM CHI, 2006.", "Warning clarity & visual cues"),
        ReferenceCitation(26, "D. Akhawe, A. Felt, \"Alice in Warningland,\" USENIX Security, 2013.", "Effective browser security warnings"),
        ReferenceCitation(27, "B. Schneier, J. Kelsey, \"Secure Audit Logs to Support Computer Forensics,\" ACM TISSEC, 1999.", "Tamper-evident hash-chained logs"),
        ReferenceCitation(28, "S. Crosby, D. Wallach, \"Efficient Data Structures for Tamper-Evident Logging,\" USENIX Security, 2009.", "Log integrity verification"),
        ReferenceCitation(30, "S. Lundberg, S.-I. Lee, \"A Unified Approach to Interpreting Model Predictions (SHAP),\" NeurIPS, 2017.", "Feature attribution"),
        ReferenceCitation(31, "V. Le Pochat et al., \"Tranco: A Research-Oriented Top Sites Ranking Hardened Against Manipulation,\" NDSS, 2019.", "Hardened domain ranking"),
        ReferenceCitation(34, "O. Sahingoz et al., \"Machine Learning Based Phishing Detection from URLs,\" Expert Syst. Appl., 2019.", "Lexical phishing classification"),
        ReferenceCitation(39, "J. Pearl, \"Probabilistic Reasoning in Intelligent Systems,\" Morgan Kaufmann, 1988.", "Noisy-OR evidence fusion"),
        ReferenceCitation(40, "S. Schiavoni et al., \"Phoenix: DGA-Based Botnet Tracking and Intelligence,\" DIMVA, 2014.", "Domain entropy & DGA detection"),
    ).associateBy { it.id }

    fun getSummary(ids: List<Int>): List<ReferenceCitation> =
        ids.mapNotNull { references[it] }
}
