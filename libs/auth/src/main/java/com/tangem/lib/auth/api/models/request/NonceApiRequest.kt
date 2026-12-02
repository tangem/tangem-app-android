package com.tangem.lib.auth.api.models.request

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

/** Request body for nonce generation (auth, upgrade, wallet flows). */
@Serializable
@JsonClass(generateAdapter = true)
data class NonceApiRequest(
    /** Base64-encoded EC public key of the device (e.g. `MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAE...`). */
    @Json(name = "devicePublicKey") val devicePublicKey: String,
)