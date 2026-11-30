package com.tangem.store.datasource.surveysparrow.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class CreateSurveySparrowResponseBody(
    @SerialName("survey_id") @Json(name = "survey_id") val surveyId: Long,
    @Json(name = "answers") val answers: List<SurveySparrowAnswerDto>,
    @Json(name = "variables") val variables: Map<String, String>,
)