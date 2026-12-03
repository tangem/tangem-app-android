package com.tangem.store.datasource.blockaid.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

/** An answer Blockaid could not produce carries the failing part with its status only, without the result fields */
@Serializable
@JsonClass(generateAdapter = true)
data class TransactionScanResponse(
    @Json(name = "validation") val validation: ValidationResponse,
    @Json(name = "simulation") val simulation: SimulationResponse?,
)