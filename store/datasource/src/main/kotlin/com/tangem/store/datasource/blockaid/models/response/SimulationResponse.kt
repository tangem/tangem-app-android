package com.tangem.store.datasource.blockaid.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class SimulationResponse(
    @Json(name = "status") val status: String,
    @SerialName("account_summary") @Json(name = "account_summary") val accountSummary: AccountSummaryResponse?,
)