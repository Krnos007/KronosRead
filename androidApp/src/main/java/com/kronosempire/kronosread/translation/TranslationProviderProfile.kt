package com.kronosempire.kronosread.translation

/** Limits and identity for one concrete provider/model quota bucket. */
internal data class TranslationProviderProfile(
    val providerId: String,
    val modelId: String,
    val requestsPerMinute: Int? = null,
    val inputTokensPerMinute: Long? = null,
    val requestsPerDay: Int? = null,
    val minimumIntervalMillis: Long = 0L,
) {
    init {
        require(providerId.isNotBlank()) { "El proveedor no puede estar vacío." }
        require(modelId.isNotBlank()) { "El modelo no puede estar vacío." }
        require(requestsPerMinute == null || requestsPerMinute > 0)
        require(inputTokensPerMinute == null || inputTokensPerMinute > 0L)
        require(requestsPerDay == null || requestsPerDay > 0)
        require(minimumIntervalMillis >= 0L)
    }

    val quotaKey: String get() = "$providerId::$modelId"

    fun toQuotaPolicy() = TranslationQuotaPolicy(
        requestsPerMinute = requestsPerMinute,
        inputTokensPerMinute = inputTokensPerMinute,
        requestsPerDay = requestsPerDay,
        minimumIntervalMillis = minimumIntervalMillis,
    )
}
