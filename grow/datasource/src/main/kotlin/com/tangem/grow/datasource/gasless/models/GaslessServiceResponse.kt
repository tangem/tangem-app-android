package com.tangem.grow.datasource.gasless.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class GaslessServiceResponse<T>(
    @Json(name = "result") val result: T,
    @SerialName("success") @Json(name = "success") val isSuccess: Boolean,
    @Json(name = "timestamp") val timestamp: String,
)