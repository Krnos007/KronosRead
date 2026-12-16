package com.kronosempire.kronosread.web

import org.junit.Assert.*
import org.junit.Test

class WebSiteProfileTest {
    private fun profile(host: String) = WebSiteProfile(
        id = host, displayName = host, host = host,
        contentSelector = "article", selectorMode = "CSS"
    )

    @Test fun matchesExactHostAndSubdomains() {
        val p = profile("example.com")
        assertTrue(p.matchesHost("example.com"))
        assertTrue(p.matchesHost("www.example.com"))
        assertTrue(p.matchesHost("chapters.example.com"))
    }

    @Test fun doesNotMatchLookalikeOrUnrelatedDomains() {
        val p = profile("example.com")
        assertFalse(p.matchesHost("notexample.com"))
        assertFalse(p.matchesHost("example.com.attacker.test"))
        assertFalse(p.matchesHost("other.test"))
    }

    @Test fun prefersMostSpecificMatchingDomain() {
        val broad = profile("example.com")
        val specific = profile("novel.example.com")
        assertEquals(specific, WebSiteProfileMatcher.bestMatch("book.novel.example.com", listOf(broad, specific)))
    }

    @Test fun rejectsInvalidSelectorsAndUnsafeDelay() {
        val invalid = profile("example.com").copy(selectorMode = "REGEX", requestDelayMillis = 10)
        assertTrue(invalid.validate().isNotEmpty())
    }

    @Test fun acceptsValidProfile() {
        assertTrue(profile("example.com").validate().isEmpty())
    }
}
