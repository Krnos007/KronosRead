package com.kronosempire.kronosread.core

/** Platform-independent book metadata used by future library and reader features. */
data class BookMetadata(
    val id: String,
    val title: String,
    val author: String? = null,
    val language: String? = null,
    val sourceFormat: String = "TXT",
)
