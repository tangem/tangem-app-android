package com.tangem.store.datasource.surveysparrow.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class SurveySparrowAnswerDto(
    @SerialName("question_id") @Json(name = "question_id") val questionId: Long,
    @Json(name = "answer") val answer: String? = null,
)