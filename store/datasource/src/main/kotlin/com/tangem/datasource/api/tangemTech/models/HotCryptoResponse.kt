package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class HotCryptoResponse(
    @Json(name = "imageHost") val imageHost: String? = null,
    @Json(name = "tokens") val tokens: List<Token>,
) {

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Token(
        @Json(name = "id") val id: String? = null,
        @Json(name = "symbol") val symbol: String? = null,
        @Json(name = "name") val name: String? = null,
        @SerialName("network_id") @Json(name = "network_id") val networkId: String? = null,
        @SerialName("current_price") @Json(name = "current_price") val currentPrice: SerializedBigDecimal? = null,
        @SerialName("price_change_percentage_24h")
        @Json(name = "price_change_percentage_24h")
        val priceChangePercentage: SerializedBigDecimal? = null,
        @SerialName("contract_address")
        @Json(name = "contract_address")
        val contractAddress: String? = null, // specific for token
        @SerialName("decimal_count") @Json(name = "decimal_count") val decimalCount: Int? = null, // specific for token
    )
}