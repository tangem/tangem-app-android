package com.tangem.store.datasource.markets.models.response

import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.ExperimentalSerializationApi
import com.tangem.core.remote.json.StrictEnumSerializer
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class TokenMarketListResponse(
    @Json(name = "imageHost") val imageHost: String?,
    @Json(name = "tokens") val tokens: List<Token>,
    @Json(name = "total") val total: Int,
    @Json(name = "limit") val limit: Int,
    @Json(name = "offset") val offset: Int,
    @Json(name = "timestamp") val timestamp: Long? = null,
    @Json(name = "summary") val summary: Summary? = null,
) {

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Token(
        @Json(name = "id") val id: String,
        @Json(name = "name") val name: String,
        @Json(name = "symbol") val symbol: String,
        @SerialName("current_price") @Json(name = "current_price") val currentPrice: SerializedBigDecimal,
        @SerialName("price_change_percentage")
        @Json(name = "price_change_percentage")
        val priceChangePercentage: PriceChangePercentage?,
        @SerialName("market_rating") @Json(name = "market_rating") val marketRating: Int?,
        @SerialName("market_cap") @Json(name = "market_cap") val marketCap: SerializedBigDecimal?,
        @SerialName("is_under_market_cap_limit")
        @Json(name = "is_under_market_cap_limit")
        val isUnderMarketCapLimit: Boolean?,
        @SerialName("staking_opportunities")
        @Json(name = "staking_opportunities")
        val stakingOpportunities: List<StakingOpportunities>?,
        @SerialName("max_yield_apy") @Json(name = "max_yield_apy") val maxYieldApy: SerializedBigDecimal?,
        @Json(name = "networks") val networks: List<Network>? = null,
        /**
         * `true` when the token is restricted for the country the request was made from — it belongs to at
         * least one visible category blocked there. Absent on older backends, which means unrestricted.
         */
        @SerialName("restricted_for_country")
        @Json(name = "restricted_for_country")
        val isRestrictedForCountry: Boolean? = null,
    ) {

        @Serializable
        @JsonClass(generateAdapter = true)
        data class Network(
            @SerialName("network_id") @Json(name = "network_id") val networkId: String,
            @SerialName("contract_address") @Json(name = "contract_address") val contractAddress: String?,
            @SerialName("decimal_count") @Json(name = "decimal_count") val decimalCount: Int?,
        )

        @Serializable
        @JsonClass(generateAdapter = true)
        data class PriceChangePercentage(
            @SerialName("24h") @Json(name = "24h") val h24: SerializedBigDecimal?,
            @SerialName("1w") @Json(name = "1w") val week1: SerializedBigDecimal?,
            @SerialName("30d") @Json(name = "30d") val day30: SerializedBigDecimal?,
        )

        @Serializable
        @JsonClass(generateAdapter = true)
        data class StakingOpportunities(
            @Json(name = "id") val id: Int?,
            @Json(name = "apy") val apy: SerializedBigDecimal?,
            @SerialName("network_id") @Json(name = "network_id") val networkId: String?,
            @SerialName("reward_type") @Json(name = "reward_type") val rewardType: RewardType?,
        )

        @OptIn(ExperimentalSerializationApi::class)
        @KeepGeneratedSerializer
        @Serializable(with = RewardType.Serializer::class)
        @JsonClass(generateAdapter = false)
        enum class RewardType {
            @SerialName("apy") @Json(name = "apy") APY,

            @SerialName("apr") @Json(name = "apr") APR,

            UNKNOWN,
            ;

            object Serializer : StrictEnumSerializer<RewardType>(generatedSerializer())
        }
    }

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Summary(
        @SerialName("max_apy") @Json(name = "max_apy") val maxApy: SerializedBigDecimal?,
    )
}