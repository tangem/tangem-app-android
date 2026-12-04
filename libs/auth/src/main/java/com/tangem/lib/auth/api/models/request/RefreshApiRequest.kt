package com.tangem.lib.auth.api.models.request

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

/** Token refresh request. */
@Serializable
@JsonClass(generateAdapter = true)
data class RefreshApiRequest(
    /** Refresh token from a previous token response. */
    @Json(name = "refreshToken") val refreshToken: String,
) {

    override fun toString(): String = "RefreshApiRequest(***)"
}