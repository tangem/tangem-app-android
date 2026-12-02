package com.tangem.store.datasource.markets.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Token market exchanges response
 *
 * @property exchanges list of exchanges
 *
[REDACTED_AUTHOR]
 */
@Serializable
@JsonClass(generateAdapter = true)
data class TokenMarketExchangesResponse(
    @Json(name = "exchanges") val exchanges: List<Exchange>,
) {

    /**
     * Exchange
     *
     * @property id            id
     * @property name          name
     * @property imageUrl      image url
     * @property isCentralized CEX (true), DEX (false)
     * @property volumeInUsd   aggregated volume in USD
     * @property trustScore    trust score
     */
    @Serializable
    @JsonClass(generateAdapter = true)
    data class Exchange(
        @SerialName("exchange_id") @Json(name = "exchange_id") val id: String,
        @Json(name = "name") val name: String,
        @SerialName("image") @Json(name = "image") val imageUrl: String?,
        @SerialName("centralized") @Json(name = "centralized") val isCentralized: Boolean,
        @SerialName("volume_usd") @Json(name = "volume_usd") val volumeInUsd: SerializedBigDecimal,
        @SerialName("trust_score") @Json(name = "trust_score") val trustScore: Int?,
    )
}