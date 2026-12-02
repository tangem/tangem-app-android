package com.tangem.grow.datasource.gasless.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class GaslessFeeRecipient(
    @SerialName("feeRecipientAddress") @Json(name = "feeRecipientAddress") val address: String,
)