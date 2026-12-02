package com.tangem.store.datasource.blockaid.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Where the request comes from: a dApp [domain], or [isNonDapp] for a transaction the wallet built itself
 */
@Serializable
@JsonClass(generateAdapter = true)
data class TransactionMetadata(
    @Json(name = "domain") val domain: String? = null,
    @SerialName("non_dapp") @Json(name = "non_dapp") val isNonDapp: Boolean? = null,
)