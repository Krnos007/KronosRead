package com.kronosempire.kronosread.processing

internal data class ReplacementPreview(val text: String, val matches: Int)

internal object TextProcessingEngine {
    private val noiseLines = listOf(
        Regex("(?i)^(advertisement|sponsored|subscribe|sign up|read more|share this (story|article)|follow us|previous|next)$"),
        Regex("(?i)^(all rights reserved|copyright(?:\\s+©)?(?:\\s+\\d{4})?.*)$"),
        Regex("(?i)^page\\s+\\d+(?:\\s+of\\s+\\d+)?$"),
        Regex("(?i)^https?://\\S+$"),
    )

    fun cleanWebText(input: String): String {
        val withoutScripts = input
            .replace(Regex("(?is)<(script|style|noscript)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?s)<[^>]+>"), " ")
            .replace("&nbsp;", " ", ignoreCase = true)
            .replace("&amp;", "&", ignoreCase = true)
            .replace("&quot;", "\"", ignoreCase = true)
            .replace("&#39;", "'", ignoreCase = true)
        val cleanedLines = withoutScripts
            .replace("\r\n", "\n")
            .replace('\r', '\n')
            .lines()
            .map { it.replace(Regex("[\\t ]+"), " ").trim() }
            .filter { line ->
                line.isNotBlank() &&
                    line.length > 1 &&
                    noiseLines.none { it.matches(line) }
            }
        return cleanedLines.joinToString("\n")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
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
