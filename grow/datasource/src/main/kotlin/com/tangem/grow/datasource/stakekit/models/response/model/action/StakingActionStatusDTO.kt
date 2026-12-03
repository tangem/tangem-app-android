package com.tangem.grow.datasource.stakekit.models.response.model.action

import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.ExperimentalSerializationApi
import com.tangem.core.remote.json.FallbackEnumSerializer
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.Serializable

@OptIn(ExperimentalSerializationApi::class)
@KeepGeneratedSerializer
@Serializable(with = StakingActionStatusDTO.Serializer::class)
@JsonClass(generateAdapter = false)
enum class StakingActionStatusDTO {
    @Json(name = "CANCELED")
    CANCELED,

    @Json(name = "CREATED")
    CREATED,

    @Json(name = "WAITING_FOR_NEXT")
    WAITING_FOR_NEXT,

    @Json(name = "PROCESSING")
    PROCESSING,

    @Json(name = "FAILED")
    FAILED,

    @Json(name = "SUCCESS")
    SUCCESS,

    UNKNOWN,
    ;

    object Serializer : FallbackEnumSerializer<StakingActionStatusDTO>(generatedSerializer(), UNKNOWN)
}