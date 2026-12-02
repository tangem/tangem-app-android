package com.tangem.grow.datasource.yield.models.incentives

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class YieldAprHistoryResponse(
    @Json(name = "chainId") val chainId: Int? = null,
    @Json(name = "tokenAddress") val tokenAddress: String? = null,
    @Json(name = "points") val points: List<YieldAprHistoryPointDto>? = null,
)

@Serializable
@JsonClass(generateAdapter = true)
data class YieldAprHistoryPointDto(
    @Json(name = "date") val date: String? = null,
    @Json(name = "baseApy") val baseApy: SerializedBigDecimal? = null,
    @Json(name = "grossRewardsApy") val grossRewardsApy: SerializedBigDecimal? = null,
    @Json(name = "grossTotalApyEst") val grossTotalApyEst: SerializedBigDecimal? = null,
    @SerialName("carriedForward") @Json(name = "carriedForward") val isCarriedForward: Boolean? = null,
)