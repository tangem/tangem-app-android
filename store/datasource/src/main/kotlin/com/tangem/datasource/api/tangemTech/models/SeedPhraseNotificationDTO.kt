package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class SeedPhraseNotificationDTO(val status: Status) {

    @Serializable
    enum class Status {
        @SerialName("notneeded")
        @Json(name = "notneeded")
        NOT_NEEDED,

        @SerialName("notified")
        @Json(name = "notified")
        NOTIFIED,

        @SerialName("declined")
        @Json(name = "declined")
        DECLINED,

        @SerialName("confirmed")
        @Json(name = "confirmed")
        CONFIRMED,

        @SerialName("rejected")
        @Json(name = "rejected")
        REJECTED,

        @SerialName("accepted")
        @Json(name = "accepted")
        ACCEPTED,
    }
}