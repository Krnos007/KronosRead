package com.kronosempire.kronosread.processing

internal enum class FilterAction {
    REMOVE,
    REPLACE,
    FOLD,
    DIM,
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

internal data class FoldedFragment(
    val id: String,
    val marker: String,
    val category: String,
    val originalText: String,
    val dimmed: Boolean = false,
)

internal data class ContextualFilterPreview(
    val originalText: String,
    val filteredText: String,
    val matchCounts: Map<String, Int>,
    val foldedFragments: List<FoldedFragment> = emptyList(),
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
        val foldedFragments = mutableListOf<FoldedFragment>()
        var foldIndex = 0

        rules.filter { it.enabled }.forEach { rule ->
            require(rule.pattern.isNotBlank()) { "La regla '" + rule.name + "' no tiene patrón." }
            require(rule.pattern.length <= MAX_PATTERN_LENGTH) { "El patrón de '" + rule.name + "' supera 500 caracteres." }
            val options = if (rule.ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
            val regex = Regex(rule.pattern, options)
            val count = regex.findAll(result).count()
            counts[rule.id] = count
            if (count == 0) return@forEach

            result = when (rule.action) {
                FilterAction.REMOVE -> regex.replace(result, "")
                FilterAction.REPLACE -> regex.replace(result, rule.replacement)
                FilterAction.FOLD, FilterAction.DIM -> regex.replace(result) { match ->
                    val id = rule.id + "-" + foldIndex++
                    val category = rule.category.ifBlank { if (rule.action == FilterAction.DIM) "texto atenuado" else "fragmento oculto" }
                    val marker = "[[_KR_FOLD_" + id + "_]]"
                    foldedFragments += FoldedFragment(id, marker, category, match.value, dimmed = rule.action == FilterAction.DIM)
                    marker
                }
            }
        }
        return ContextualFilterPreview(input, result, counts, foldedFragments)
    }
}
