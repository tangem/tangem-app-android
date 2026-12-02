package com.tangem.grow.datasource.stakekit.models.request

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
@Suppress("BooleanPropertyNaming")
data class ConstructTransactionRequestBody(
    @Json(name = "gasArgs")
    val gasArgs: GasArgs? = null,
    @Json(name = "ledgerWalletAPICompatible")
    val ledgerWalletAPICompatible: Boolean? = null,
) {
    @Serializable
    @JsonClass(generateAdapter = true)
    data class GasArgs(
        // cosmos-specific
        @Json(name = "gasPrice")
        val gasPrice: SerializedBigDecimal? = null,
        // EVM eip 1559 specific
        @Json(name = "type")
        val type: Int? = null,
        @Json(name = "maxFeePerGas")
        val maxFeePerGas: SerializedBigDecimal? = null,
        @Json(name = "maxPriorityFeePerGas")
        val maxPriorityFeePerGas: SerializedBigDecimal? = null,
    )
}