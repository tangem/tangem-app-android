package com.tangem.datasource.api.promotion.models

import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.ExperimentalSerializationApi
import com.tangem.core.remote.json.FallbackEnumSerializer
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class PromotionRegistrationsResponse(
    @Json(name = "id") val id: Int,
    @Json(name = "results") val results: List<ResultDto>,
) {

    /** [payout] is `null` when the campaign has no `payoutNeeded`, even for an enrolled wallet. */
    @Serializable
    @JsonClass(generateAdapter = true)
    data class ResultDto(
        @Json(name = "walletId") val walletId: String,
        @Json(name = "status") val status: Status,
        @Json(name = "payout") val payout: PayoutDto?,
    )

    @Serializable
    @JsonClass(generateAdapter = true)
    data class PayoutDto(
        @Json(name = "userAddress") val userAddress: String,
        @Json(name = "tokenAddress") val tokenAddress: String,
        @Json(name = "networkId") val networkId: String,
    )

    /** Values unknown to this app version parse as `UNKNOWN`, see `addPromotionEnumFallbackAdapters`. */
    @OptIn(ExperimentalSerializationApi::class)
    @KeepGeneratedSerializer
    @Serializable(with = Status.Serializer::class)
    @JsonClass(generateAdapter = false)
    enum class Status {
        @SerialName("enrolled")
        @Json(name = "enrolled")
        ENROLLED,

        @SerialName("already_enrolled")
        @Json(name = "already_enrolled")
        ALREADY_ENROLLED,

        @SerialName("ineligible")
        @Json(name = "ineligible")
        INELIGIBLE,

        UNKNOWN,
        ;

        object Serializer : FallbackEnumSerializer<Status>(generatedSerializer(), UNKNOWN)
    }
}