package com.tangem.store.datasource.surveysparrow.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class SurveySparrowQuestionsDto(
    @SerialName("data")
    @Json(name = "data")
    val questions: List<SurveySparrowQuestionDto>,
)