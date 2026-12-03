package com.tangem.grow.datasource.polymarket.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

/**
 * Response of `GET /api/predictions/v1/events/{eventId}` (BFF `EventResponse`).
 */
@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketEventResponse(
    @Json(name = "event") val event: PolymarketEventDto,
)