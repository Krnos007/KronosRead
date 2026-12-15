package com.kronosempire.kronosread.core

import kotlin.test.Test
import kotlin.test.assertEquals

class BookMetadataTest {
    @Test
    fun keepsBookIdentityAndTitle() {
        val book = BookMetadata(id = "book-1", title = "Mi primer libro")
        assertEquals("book-1", book.id)
        assertEquals("Mi primer libro", book.title)
        assertEquals("TXT", book.sourceFormat)
    }
}
