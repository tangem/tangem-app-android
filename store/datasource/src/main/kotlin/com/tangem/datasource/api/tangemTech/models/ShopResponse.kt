package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Shop response
 *
 * @property isOrderingAvailable ordering availability
 *
[REDACTED_AUTHOR]
 */
@Serializable
@JsonClass(generateAdapter = true)
data class ShopResponse(
    @SerialName("canOrder") @Json(name = "canOrder") val isOrderingAvailable: Boolean,
)