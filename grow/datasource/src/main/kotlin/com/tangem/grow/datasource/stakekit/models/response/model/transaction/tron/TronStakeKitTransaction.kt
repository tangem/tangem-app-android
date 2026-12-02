package com.tangem.grow.datasource.stakekit.models.response.model.transaction.tron

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class TronStakeKitTransaction(
    @SerialName("raw_data_hex")
    @Json(name = "raw_data_hex")
    val rawDataHex: String,
)