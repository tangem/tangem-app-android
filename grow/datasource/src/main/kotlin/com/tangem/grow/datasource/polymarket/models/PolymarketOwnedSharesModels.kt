package com.tangem.grow.datasource.polymarket.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketOwnedSharesRequest(
    @Json(name = "depositWalletAddress") val depositWalletAddress: String,
    @Json(name = "conditionIds") val conditionIds: List<String>,
)

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketOwnedSharesResponse(
    @Json(name = "markets") val markets: List<PolymarketOwnedSharesMarketDto>,
    @Json(name = "dataFetchedAt") val dataFetchedAt: String? = null,
)

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketOwnedSharesMarketDto(
    @Json(name = "conditionId") val conditionId: String,
    @Json(name = "outcomes") val outcomes: List<PolymarketOwnedSharesOutcomeDto>,
)

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketOwnedSharesOutcomeDto(
    @Json(name = "assetId") val assetId: String,
    @Json(name = "shares") val shares: SerializedBigDecimal,
    @Json(name = "avgPrice") val avgPrice: SerializedBigDecimal? = null,
    @Json(name = "curPrice") val curPrice: SerializedBigDecimal? = null,
)