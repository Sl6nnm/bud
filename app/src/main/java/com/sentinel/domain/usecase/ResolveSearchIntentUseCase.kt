package com.sentinel.domain.usecase

import javax.inject.Inject

enum class TargetKind { USERNAME, PHONE, EMAIL, DOMAIN, PERSON_NAME, FREE_QUESTION }

data class ResolvedSearchTarget(
    val kind: TargetKind,
    val normalizedValue: String,
    val displayLabel: String,
)

data class SearchExecutionPlan(
    val rawQuery: String,
    val targets: List<ResolvedSearchTarget>,
    val ftsKeywords: List<String>,
)

class ResolveSearchIntentUseCase @Inject constructor() {
    private val handleRegex = Regex("""@[A-Za-z0-9_]{3,32}""")
    private val phoneRegex = Regex("""\+?\d[\d\s-]{7,15}\d""")
    private val emailRegex = Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}""")
    private val domainRegex = Regex("""\b(?:[a-z0-9-]+\.)+(?:om|com|net|org|io|shop|xyz|top|tk|co)\b""", RegexOption.IGNORE_CASE)
    private val questionPrefixes = setOf("who", "what", "where", "find", "check", "lookup", "search", "is", "show", "get")

    operator fun invoke(input: String): SearchExecutionPlan {
        val trimmed = input.trim()
        val targets = mutableListOf<ResolvedSearchTarget>()

        emailRegex.findAll(trimmed).forEach {
            targets += ResolvedSearchTarget(TargetKind.EMAIL, it.value.lowercase(), it.value)
        }
        handleRegex.findAll(trimmed).forEach {
            val clean = it.value.removePrefix("@")
            targets += ResolvedSearchTarget(TargetKind.USERNAME, clean, "@$clean")
        }
        phoneRegex.findAll(trimmed).forEach {
            val digits = it.value.filter { ch -> ch.isDigit() }
            if (digits.length >= 8) targets += ResolvedSearchTarget(TargetKind.PHONE, digits, it.value.trim())
        }
        domainRegex.findAll(trimmed).forEach {
            val dom = it.value.lowercase()
            if (targets.none { t -> t.normalizedValue.contains(dom) }) {
                targets += ResolvedSearchTarget(TargetKind.DOMAIN, dom, dom)
            }
        }

        if (targets.isEmpty() && trimmed.isNotBlank()) {
            val cleaned = trimmed
                .replace(Regex("""^(who is|who owns|find info on|search for|lookup|check)\s+""", RegexOption.IGNORE_CASE), "")
                .trim('?', '"', ' ')
            targets += ResolvedSearchTarget(
                kind = if (cleaned.split(" ").size <= 3) TargetKind.PERSON_NAME else TargetKind.FREE_QUESTION,
                normalizedValue = cleaned,
                displayLabel = cleaned,
            )
        }

        val keywords = trimmed.split(Regex("""[\s,;|?]+"""))
            .map { it.trim('@', '+', '"', '\'') }
            .filter { it.length >= 3 && it.lowercase() !in questionPrefixes }
            .distinct()

        return SearchExecutionPlan(rawQuery = trimmed, targets = targets, ftsKeywords = keywords)
    }
}
