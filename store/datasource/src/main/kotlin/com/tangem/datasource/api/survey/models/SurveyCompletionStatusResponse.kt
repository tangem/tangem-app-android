package com.tangem.datasource.api.survey.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class SurveyCompletionStatusResponse(
    @SerialName("completed") @Json(name = "completed") val isCompleted: Boolean,
)