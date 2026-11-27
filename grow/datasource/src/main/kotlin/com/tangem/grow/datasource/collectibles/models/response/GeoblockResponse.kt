package com.tangem.grow.datasource.collectibles.models.response

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Response for GET /api/v1/geoblock
 *
 * The backend also returns `ipAddress`; the app does not keep it.
 */
@Serializable
data class GeoblockResponse(
    @SerialName("blocked")
    val isBlocked: Boolean,
    @SerialName("countryCode")
    val countryCode: String? = null,
)