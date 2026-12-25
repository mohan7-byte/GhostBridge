package com.ghostbridge.app.host.alerts

object OtpExtractor {
    private val keywordBeforeRegex = Regex(
        pattern = "(?:otp|one[-\\s]?time\\s+(?:password|passcode|code)|verification\\s+code|verify\\s+code|security\\s+code|auth(?:entication)?\\s+code|login\\s+code|passcode|secret\\s+code|2fa|code|pin)[^0-9]{0,32}?\\b(\\d{4,8})\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val keywordAfterRegex = Regex(
        pattern = "\\b(\\d{4,8})\\b[^0-9]{0,28}?(?:is\\s+(?:your|the)\\s+)?(?:otp|one[-\\s]?time|verification|verify|security|auth|login|passcode|2fa|code|pin)",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val fallbackKeywordRegex = Regex(
        pattern = "\\b(otp|code|verification|verify|pin|passcode|password|token|2fa|secret|auth)\\b",
        options = setOf(RegexOption.IGNORE_CASE)
    )

    private val genericDigitsRegex = Regex("\\b(\\d{4,8})\\b")

    fun extract(text: String): String? {
        if (text.isBlank()) return null
        val normalized = text.replace('\n', ' ').replace('\r', ' ')

        keywordBeforeRegex.find(normalized)?.groupValues?.getOrNull(1)?.let { return it }
        keywordAfterRegex.find(normalized)?.groupValues?.getOrNull(1)?.let { return it }

        if (fallbackKeywordRegex.containsMatchIn(normalized)) {
            val candidates = genericDigitsRegex.findAll(normalized).map { it.groupValues[1] }.toList()
            return candidates.firstOrNull { it.length == 6 }
                ?: candidates.firstOrNull { it.length in 4..8 }
        }
        return null
    }
}
