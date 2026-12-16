package com.kronosempire.kronosread.processing

internal data class ReplacementPreview(val text: String, val matches: Int)

internal data class CleanupOptions(
    val removeDuplicateParagraphs: Boolean = true,
    val removePromotionalLines: Boolean = true,
    val removeNavigationLines: Boolean = true,
    val removeWatermarks: Boolean = true,
)

internal data class CleanupPreview(
    val originalText: String,
    val cleanedText: String,
    val removedDuplicates: Int,
    val removedPromotions: Int,
    val removedNavigation: Int,
    val removedWatermarks: Int,
) {
    val totalRemoved: Int
        get() = removedDuplicates + removedPromotions + removedNavigation + removedWatermarks
}

internal object TextProcessingEngine {
    private val navigationLines = listOf(
        Regex("(?i)^(previous|next|previous chapter|next chapter|contents|table of contents|back to top|page\\s+\\d+(?:\\s+of\\s+\\d+)?)$"),
        Regex("(?i)^(anterior|siguiente|capítulo anterior|capítulo siguiente|índice|volver arriba|página\\s+\\d+(?:\\s+de\\s+\\d+)?)$"),
        Regex("(?i)^(上一章|下一章|目录|返回顶部|第\\s*\\d+\\s*页)$"),
    )
    private val promotionLines = listOf(
        Regex("(?i).*(subscribe|sign up|follow us|share this (story|article)|leave a comment|rate this novel|join our discord|read more chapters|download our app).*"),
        Regex("(?i).*(suscríbete|síguenos|comparte esta (historia|novela)|deja un comentario|valora esta novela|únete a nuestro discord|descarga nuestra aplicación).*"),
        Regex("(?i).*(订阅|关注我们|分享本章|留下评论|加入我们的群组|下载我们的应用).*"),
    )
    private val watermarkLines = listOf(
        Regex("(?i)^(https?://)?(www\\.)?([a-z0-9-]+\\.)*(novelupdates|webnovel|wattpad|wuxiaworld|royalroad)\\.[a-z.]+/?$"),
        Regex("(?i)^read (this|the) (novel|chapter) (on|at) https?://\\S+$"),
        Regex("(?i)^translated (by|at)\\s*[:：-]?.{0,100}$"),
        Regex("(?i)^reuploaded (by|from)\\s*[:：-]?.{0,100}$"),
    )

    fun previewCleanup(input: String, options: CleanupOptions = CleanupOptions()): CleanupPreview {
        val normalized = input.replace("\\r\\n", "\\n").replace('\\r', '\\n')
        val blocks = Regex("\\n[ \\t]*\\n+").split(normalized)
        val output = mutableListOf<String>()
        var duplicates = 0
        var promotions = 0
        var navigation = 0
        var watermarks = 0
        var previousKey: String? = null

        for (rawBlock in blocks) {
            val block = rawBlock.lines().joinToString("\\n") { it.replace(Regex("[\\\\t ]+"), " ").trim() }.trim()
            if (block.isBlank()) continue
            val key = block.lowercase().replace(Regex("\\s+"), " ").trim()
            if (options.removeDuplicateParagraphs && key.length >= 35 && key == previousKey) {
                duplicates++
                continue
            }
            val lines = block.lines()
            val kept = lines.filter { line ->
                val normalizedLine = line.trim()
                when {
                    options.removeNavigationLines && navigationLines.any { it.matches(normalizedLine) } -> { navigation++; false }
                    options.removePromotionalLines && promotionLines.any { it.matches(normalizedLine) } -> { promotions++; false }
                    options.removeWatermarks && watermarkLines.any { it.matches(normalizedLine) } -> { watermarks++; false }
                    else -> true
                }
            }
            val result = kept.joinToString("\\n").trim()
            if (result.isNotBlank()) {
                output += result
                previousKey = result.lowercase().replace(Regex("\\s+"), " ").trim()
            } else {
                previousKey = null
            }
        }
        val cleaned = output.joinToString("\\n\\n").replace(Regex("\\n{3,}"), "\\n\\n").trim()
        return CleanupPreview(input, cleaned, duplicates, promotions, navigation, watermarks)
    }

    fun cleanWebText(input: String): String {
        val withoutScripts = input
            .replace(Regex("(?is)<(script|style|noscript)[^>]*>.*?</\\\\1>"), " ")
            .replace(Regex("(?s)<[^>]+>"), " ")
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)
            .replace("&quot;", "\\\"", ignoreCase = true)
            .replace("&#39;", "'", ignoreCase = true)
        return previewCleanup(withoutScripts).cleanedText
            .replace(Regex("[\\\\t ]+"), " ")
    }

    fun previewRegex(
        input: String,
        pattern: String,
        replacement: String,
        ignoreCase: Boolean = true,
    ): ReplacementPreview {
        require(pattern.isNotBlank()) { "Escribe una expresión regular." }
        val regex = Regex(pattern, if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet())
        val count = regex.findAll(input).count()
        return ReplacementPreview(regex.replace(input, replacement), count)
    }
}
