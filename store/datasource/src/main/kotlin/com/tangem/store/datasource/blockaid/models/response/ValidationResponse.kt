package com.tangem.store.datasource.blockaid.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class ValidationResponse(
    @Json(name = "status") val status: String,
    @SerialName("result_type") @Json(name = "result_type") val resultType: String?,
    @Json(name = "description") val description: String?,
    @Json(name = "classification") val classification: String? = null,
)