package com.tangem.grow.datasource.stakekit.models.request

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class YieldBalanceRequestBody(
    @Json(name = "addresses") val addresses: Address,
    @Json(name = "args") val args: YieldBalanceRequestArgs,
    @Json(name = "integrationId") val integrationId: String,
) {

    @Serializable
    @JsonClass(generateAdapter = true)
    data class YieldBalanceRequestArgs(
        @Json(name = "validatorAddresses") val validatorAddresses: List<String>,
    )
}