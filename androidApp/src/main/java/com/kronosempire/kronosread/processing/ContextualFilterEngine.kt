package com.kronosempire.kronosread.processing

internal enum class FilterAction {
    REMOVE,
    REPLACE,
    FOLD,
}

internal data class ContextualFilterRule(
    val id: String,
    val name: String,
    val category: String,
    val pattern: String,
    val action: FilterAction,
    val replacement: String = "",
    val enabled: Boolean = true,
    val ignoreCase: Boolean = true,
    val scopeBookId: String? = null,
)

internal data class ContextualFilterPreview(
    val originalText: String,
    val filteredText: String,
    val matchCounts: Map<String, Int>,
) {
    val totalMatches: Int get() = matchCounts.values.sum()
}

internal object ContextualFilterEngine {
    private const val MAX_PATTERN_LENGTH = 500
    private const val MAX_TEXT_LENGTH = 10_000_000

    fun rulesForBook(rules: List<ContextualFilterRule>, bookId: String): List<ContextualFilterRule> =
        rules.filter { it.scopeBookId == null || it.scopeBookId == bookId }

    fun preview(input: String, rules: List<ContextualFilterRule>): ContextualFilterPreview {
        require(input.length <= MAX_TEXT_LENGTH) { "El texto supera el límite de procesamiento de 10 MB." }
        var result = input
        val counts = linkedMapOf<String, Int>()

        rules.filter { it.enabled }.forEach { rule ->
            require(rule.pattern.isNotBlank()) { "La regla '" + rule.name + "' no tiene patrón." }
            require(rule.pattern.length <= MAX_PATTERN_LENGTH) { "El patrón de '" + rule.name + "' supera 500 caracteres." }
            val options = if (rule.ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
            val regex = Regex(rule.pattern, options)
            val count = regex.findAll(result).count()
            counts[rule.id] = count
            if (count == 0) return@forEach

            val replacement = when (rule.action) {
                FilterAction.REMOVE -> ""
                FilterAction.REPLACE -> rule.replacement
                FilterAction.FOLD -> "〔" + rule.category.ifBlank { "fragmento oculto" } + "〕"
            }
            result = regex.replace(result, replacement)
        }
        return ContextualFilterPreview(input, result, counts)
    }
}
