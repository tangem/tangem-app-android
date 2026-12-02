package com.tangem.grow.datasource.stakekit.models.response.model.transaction

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.grow.datasource.stakekit.models.response.model.TokenDTO
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class StakingGasEstimateDTO(
    @Json(name = "amount")
    val amount: SerializedBigDecimal,
    @Json(name = "token")
    val token: TokenDTO,
    @Json(name = "gasLimit")
    val gasLimit: String?,
)