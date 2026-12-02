package com.tangem.grow.datasource.stakekit.models.response.model.transaction

import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.ExperimentalSerializationApi
import com.tangem.core.remote.json.FallbackEnumSerializer
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@OptIn(ExperimentalSerializationApi::class)
@KeepGeneratedSerializer
@Serializable(with = StakingTransactionStatusDTO.Serializer::class)
@JsonClass(generateAdapter = false)
enum class StakingTransactionStatusDTO {
    @Json(name = "NOT_FOUND")
    NOT_FOUND,

    @Json(name = "CREATED")
    CREATED,

    @Json(name = "BLOCKED")
    BLOCKED,

    @Json(name = "WAITING_FOR_SIGNATURE")
    WAITING_FOR_SIGNATURE,

    @Json(name = "SIGNED")
    SIGNED,

    @Json(name = "BROADCASTED")
    BROADCASTED,

    @Json(name = "PENDING")
    PENDING,

    @Json(name = "CONFIRMED")
    CONFIRMED,

    @Json(name = "FAILED")
    FAILED,

    @Json(name = "SKIPPED")
    SKIPPED,

    UNKNOWN,
    ;

    object Serializer : FallbackEnumSerializer<StakingTransactionStatusDTO>(generatedSerializer(), UNKNOWN)
}