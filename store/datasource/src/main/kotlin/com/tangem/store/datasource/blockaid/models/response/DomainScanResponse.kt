package com.tangem.store.datasource.blockaid.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class DomainScanResponse(
    @Json(name = "status") val status: String,
    @SerialName("is_malicious") @Json(name = "is_malicious") val isMalicious: Boolean?,
)