package com.tangem.store.datasource.surveysparrow.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class SurveySparrowResponsesDto(
    @Json(name = "data") val data: List<SurveySparrowResponseDto>,
)