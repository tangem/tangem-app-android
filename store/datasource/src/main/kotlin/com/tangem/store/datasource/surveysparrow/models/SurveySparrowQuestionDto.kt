package com.tangem.store.datasource.surveysparrow.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** All but the id and the type are optional: the vendor's schema leaves most fields out. */
@Serializable
@JsonClass(generateAdapter = true)
data class SurveySparrowQuestionDto(
    @Json(name = "id")
    val id: Long,
    @Json(name = "type")
    val type: String,
    @SerialName("rtxt")
    @Json(name = "rtxt")
    val text: String? = null,
    @SerialName("is_required")
    @Json(name = "is_required")
    val isRequired: Boolean? = null,
    @SerialName("has_display_logic")
    @Json(name = "has_display_logic")
    val hasDisplayLogic: Boolean? = null,
    @Json(name = "position")
    val position: String? = null,
    @Json(name = "section")
    val section: Section? = null,
    @Json(name = "properties")
    val properties: Properties? = null,
) {

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Section(
        @Json(name = "position")
        val position: String? = null,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Properties(
        @Json(name = "data")
        val data: Data? = null,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class Data(
        @Json(name = "start")
        val start: Int? = null,
        @Json(name = "step")
        val step: Int? = null,
    )
}