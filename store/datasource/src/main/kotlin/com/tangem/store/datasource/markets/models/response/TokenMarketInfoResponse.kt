package com.tangem.store.datasource.markets.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedIsoDateTime
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class TokenMarketInfoResponse(
    @Json(name = "id")
    val id: String,
    @Json(name = "name")
    val name: String,
    @Json(name = "symbol")
    val symbol: String,
    @SerialName("current_price")
    @Json(name = "current_price")
    val currentPrice: SerializedBigDecimal,
    @SerialName("price_change_percentage")
    @Json(name = "price_change_percentage")
    val priceChangePercentage: PriceChangePercentage?,
    @Json(name = "networks")
    val networks: List<Network>?,
    @SerialName("short_description")
    @Json(name = "short_description")
    val shortDescription: String?,
    @SerialName("full_description")
    @Json(name = "full_description")
    val fullDescription: String?,
    @Json(name = "insights")
    val insights: Insights?,
    @Json(name = "metrics")
    val metrics: Metrics?,
    @SerialName("security_data")
    @Json(name = "security_data")
    val securityData: SecurityData?,
    @Json(name = "links")
    val links: Links?,
    @SerialName("price_performance")
    @Json(name = "price_performance")
    val pricePerformance: PricePerformance?,
    @SerialName("exchanges_amount")
    @Json(name = "exchanges_amount")
    val exchangesAmount: Int?,
) {

    @Serializable
    @JsonClass(generateAdapter = true)
    data class PriceChangePercentage(
        @SerialName("24h")
        @Json(name = "24h")
        val day: SerializedBigDecimal?,
        @SerialName("1w")
        @Json(name = "1w")
        val week: SerializedBigDecimal?,
        @SerialName("1m")
        @Json(name = "1m")
        val month: SerializedBigDecimal?,
        @SerialName("3m")
        @Json(name = "3m")
        val threeMonths: SerializedBigDecimal?,
        @SerialName("6m")
        @Json(name = "6m")
        val sixMonths: SerializedBigDecimal?,
        @SerialName("1y")
        @Json(name = "1y")
        val year: SerializedBigDecimal?,
        @SerialName("all_time")
        @Json(name = "all_time")
        val allTime: SerializedBigDecimal?,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    @Suppress("BooleanPropertyNaming")
    data class Network(
        @SerialName("network_id")
        @Json(name = "network_id")
        val networkId: String,
        @Json(name = "exchangeable")
        val exchangeable: Boolean = false,
        @SerialName("contract_address")
        @Json(name = "contract_address")
        val contractAddress: String?,
        @SerialName("decimal_count")
        @Json(name = "decimal_count")
        val decimalCount: Int?,
        @Json(name = "featured")
        val featured: Boolean? = false,
        @Json(name = "popular")
        val popular: Boolean? = false,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Insights(
        @SerialName("holders_change")
        @Json(name = "holders_change")
        val holdersChange: Change?,
        @SerialName("liquidity_change")
        @Json(name = "liquidity_change")
        val liquidityChange: Change?,
        @SerialName("buy_pressure_change")
        @Json(name = "buy_pressure_change")
        val buyPressureChange: Change?,
        @SerialName("experienced_buyer_change")
        @Json(name = "experienced_buyer_change")
        val experiencedBuyerChange: Change?,
        @SerialName("networks")
        @Json(name = "networks")
        val sourceNetworks: List<SourceNetwork>?,
    ) {
        @Serializable
        @JsonClass(generateAdapter = true)
        data class SourceNetwork(
            @SerialName("network_id")
            @Json(name = "network_id")
            val id: String,
            @SerialName("network_name")
            @Json(name = "network_name")
            val name: String,
        )
    }

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Change(
        @SerialName("24h")
        @Json(name = "24h")
        val day: SerializedBigDecimal?,
        @SerialName("1w")
        @Json(name = "1w")
        val week: SerializedBigDecimal?,
        @SerialName("1m")
        @Json(name = "1m")
        val month: SerializedBigDecimal?,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Metrics(
        @SerialName("market_rating")
        @Json(name = "market_rating")
        val marketRating: Int?,
        @SerialName("market_rating_change_24h")
        @Json(name = "market_rating_change_24h")
        val marketRatingChange24h: Int?,
        @SerialName("circulating_supply")
        @Json(name = "circulating_supply")
        val circulatingSupply: SerializedBigDecimal?,
        @SerialName("market_cap")
        @Json(name = "market_cap")
        val marketCap: SerializedBigDecimal?,
        @SerialName("volume_24h")
        @Json(name = "volume_24h")
        val volume24h: SerializedBigDecimal?,
        @SerialName("max_supply")
        @Json(name = "max_supply")
        val maxSupply: SerializedBigDecimal?,
        @SerialName("fully_diluted_valuation")
        @Json(name = "fully_diluted_valuation")
        val fullyDilutedValuation: SerializedBigDecimal?,
        @SerialName("fully_diluted_valuation_change_24h")
        @Json(name = "fully_diluted_valuation_change_24h")
        val fullyDilutedValuationChange24H: SerializedBigDecimal?,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Links(
        @SerialName("official_links")
        @Json(name = "official_links")
        val officialLinks: List<Link>? = null,
        @Json(name = "social")
        val social: List<Link>? = null,
        @Json(name = "repository")
        val repository: List<Link>? = null,
        @SerialName("blockchain_site")
        @Json(name = "blockchain_site")
        val blockchainSite: List<Link>? = null,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Link(
        @Json(name = "title")
        val title: String,
        @Json(name = "id")
        val id: String?,
        @Json(name = "link")
        val link: String,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class PricePerformance(
        @SerialName("24h")
        @Json(name = "24h")
        val day: Range?,
        @SerialName("1m")
        @Json(name = "1m")
        val month: Range?,
        @SerialName("all_time")
        @Json(name = "all_time")
        val allTime: Range?,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class SecurityData(
        @SerialName("total_security_score")
        @Json(name = "total_security_score")
        val totalSecurityScore: Float,
        @SerialName("provider_data")
        @Json(name = "provider_data")
        val providerData: List<ProviderData>,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class ProviderData(
        @SerialName("provider_id")
        @Json(name = "provider_id")
        val providerId: String,
        @SerialName("provider_name")
        @Json(name = "provider_name")
        val providerName: String,
        @Json(name = "link")
        val link: String?,
        @SerialName("security_score")
        @Json(name = "security_score")
        val securityScore: Float,
        @SerialName("last_audit_date")
        @Json(name = "last_audit_date")
        val lastAuditDate: SerializedIsoDateTime?,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Range(
        @SerialName("low_price")
        @Json(name = "low_price")
        val low: SerializedBigDecimal?,
        @SerialName("high_price")
        @Json(name = "high_price")
        val high: SerializedBigDecimal?,
    )
}