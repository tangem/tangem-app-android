package com.tangem.data.search.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
internal data class SearchHistoryDTO(
    @SerialName("textHints") val textHints: List<TextHintDTO> = emptyList(),
    @SerialName("recentTokens") val recentTokens: List<RecentTokenDTO> = emptyList(),
)

@Serializable
internal data class TextHintDTO(
    @SerialName("text") val text: String,
    @SerialName("timestamp") val timestamp: Long,
)

/**
 * @param appCurrencyCode currency code (e.g. "USD") the [pricePlain] was quoted in
 */
@Serializable
internal data class RecentTokenDTO(
    @SerialName("id") val id: String,
    @SerialName("name") val name: String,
    @SerialName("symbol") val symbol: String,
    @SerialName("imageUrl") val imageUrl: String?,
    @SerialName("timestamp") val timestamp: Long,
    @SerialName("pricePlain") val pricePlain: String,
    @SerialName("appCurrencyCode") val appCurrencyCode: String,
    @SerialName("appCurrencySymbol") val appCurrencySymbol: String,
    @SerialName("priceChangePercent") val priceChangePercent: String,
    @SerialName("priceChangeDirection") val priceChangeDirection: String,
    @SerialName("marketCap") val marketCap: String?,
    @SerialName("ratingPosition") val ratingPosition: String?,
    @SerialName("isUnder100kMarketCap") val isUnder100kMarketCap: Boolean,
    @SerialName("stakingRateText") val stakingRateText: String?,
)