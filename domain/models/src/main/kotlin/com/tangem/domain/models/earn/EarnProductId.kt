package com.tangem.domain.models.earn

import kotlinx.serialization.Serializable

@Serializable
@JvmInline
value class EarnProductId(val value: String) {

    val productKey: String get() = value.substringBefore(SEPARATOR)

    val variant: String? get() = value.substringAfter(SEPARATOR, missingDelimiterValue = "").ifEmpty { null }

    companion object {
        const val SEPARATOR = ':'

        fun offer(productKey: String, variant: String): EarnProductId = EarnProductId("$productKey$SEPARATOR$variant")
    }
}