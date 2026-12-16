package com.kronosempire.kronosread.web

/**
 * Site-specific extraction rules inspired by the parser/profile architecture of WebToEpub.
 * This is a native Kotlin model; it does not embed or copy WebToEpub parser code.
 */
internal data class WebSiteProfile(
    val id: String,
    val displayName: String,
    val host: String,
    val contentSelector: String = "article",
    val selectorMode: String = "CSS",
    val titleSelector: String = "h1",
    val chapterLinkSelector: String = "a[href]",
    val removeSelectors: List<String> = emptyList(),
    val nextChapterSelector: String = "a[rel=next]",
    val requestDelayMillis: Long = 1_200L,
) {
    fun matchesHost(candidateHost: String?): Boolean {
        val expected = host.trim().lowercase().removePrefix("www.")
        val actual = candidateHost?.trim()?.lowercase()?.removePrefix("www.") ?: return false
        return expected.isNotBlank() && (actual == expected || actual.endsWith(".$expected"))
    }

    fun validate(): List<String> = buildList {
        if (id.isBlank()) add("El identificador del perfil está vacío.")
        if (displayName.isBlank()) add("El nombre del perfil está vacío.")
        if (host.isBlank() || host.contains("/") || host.contains(":")) add("El dominio del perfil no es válido.")
        if (selectorMode.uppercase() !in setOf("CSS", "XPATH")) add("El modo debe ser CSS o XPath.")
        if (contentSelector.isBlank()) add("El selector del contenido está vacío.")
        if (requestDelayMillis !in 500L..15_000L) add("La espera debe estar entre 500 y 15000 ms.")
        if (removeSelectors.size > 30) add("Un perfil admite hasta 30 selectores de limpieza.")
        if (removeSelectors.any(String::isBlank)) add("Hay un selector de limpieza vacío.")
    }
}

internal object WebSiteProfileMatcher {
    fun bestMatch(host: String?, profiles: List<WebSiteProfile>): WebSiteProfile? =
        profiles.asSequence()
            .filter { it.validate().isEmpty() && it.matchesHost(host) }
            .maxByOrNull { it.host.trim().removePrefix("www.").count { c -> c == '.' } * 1000 + it.host.length }
}
