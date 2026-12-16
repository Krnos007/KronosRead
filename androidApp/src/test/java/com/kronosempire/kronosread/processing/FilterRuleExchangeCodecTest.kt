package com.kronosempire.kronosread.processing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FilterRuleExchangeCodecTest {
    private val sample = listOf(
        ContextualFilterRule("one", "Promo, banner", "Promoción", "promo|banner", FilterAction.REMOVE),
        ContextualFilterRule("two", "Texto \"especial\"", "Notas", "note", FilterAction.REPLACE, "línea\ntraducida", enabled = false, ignoreCase = false, scopeBookId = "book-2")
    )

    @Test
    fun jsonRoundTripPreservesAllRuleFields() {
        val decoded = FilterRuleExchangeCodec.decodeJson(FilterRuleExchangeCodec.encodeJson(sample))
        assertEquals(sample, decoded.accepted)
        assertTrue(decoded.invalid.isEmpty())
    }

    @Test
    fun csvRoundTripHandlesCommasQuotesAndNewlines() {
        val decoded = FilterRuleExchangeCodec.decodeCsv(FilterRuleExchangeCodec.encodeCsv(sample))
        assertEquals(sample, decoded.accepted)
        assertTrue(decoded.invalid.isEmpty())
    }

    @Test
    fun duplicateAndInvalidRegexAreReportedWithoutImporting() {
        val existing = listOf(sample.first())
        val incoming = sample + ContextualFilterRule("bad", "Bad", "Test", "[", FilterAction.REMOVE)
        val preview = FilterRuleExchangeCodec.decodeJson(FilterRuleExchangeCodec.encodeJson(incoming), existing)
        assertEquals(listOf("Promo, banner"), preview.duplicates)
        assertEquals(1, preview.accepted.size)
        assertEquals(1, preview.invalid.size)
    }

    @Test
    fun wrongFormatAndMalformedCsvAreRejected() {
        assertTrue(runCatching { FilterRuleExchangeCodec.decodeJson("{\"format\":\"other\",\"version\":1,\"rules\":[]}") }.isFailure)
        assertTrue(runCatching { FilterRuleExchangeCodec.decodeCsv("id,name\n1,\"broken") }.isFailure)
    }
}
