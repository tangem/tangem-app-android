package com.tangem.store.datasource.surveysparrow.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.core.remote.json.AnyValueSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Any? is required because the API returns question_id as Long for survey questions but as String
// ("startTime", "submittedTime", etc.) for metadata answers, and answer as Int for ratings but
// as String for other answer types.
@Serializable
@JsonClass(generateAdapter = true)
data class SurveySparrowGetAnswerDto(
    @SerialName("question_id")
    @Serializable(with = AnyValueSerializer::class)
    @Json(name = "question_id")
    val questionId: Any?,
    @Serializable(with = AnyValueSerializer::class)
    @Json(name = "answer")
    val answer: Any?,
)