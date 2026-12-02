package com.tangem.grow.datasource.express.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class ExpressErrorResponse(
    @Json(name = "error")
    val error: ExpressError,
)

@Serializable
@JsonClass(generateAdapter = true)
data class ExpressError(
    @Json(name = "code")
    val code: Int,

    @Json(name = "description")
    val description: String?,

    @Json(name = "value")
    val value: ExpressErrorValue?,
)

@Serializable
@JsonClass(generateAdapter = true)
data class ExpressErrorValue(
    @Json(name = "minAmount")
    val minAmount: String?,

    @Json(name = "maxAmount")
    val maxAmount: String?,

    @Json(name = "decimals")
    val decimals: Int?,

    @Json(name = "currentAllowance")
    val currentAllowance: SerializedBigDecimal?,

    @Json(name = "receivedFromDecimals")
    val receivedFromDecimals: Int?,

    @Json(name = "expressFromDecimals")
    val expressFromDecimals: Int?,

    @Json(name = "fromAmount")
    val fromAmount: String?,

    @Json(name = "fromAmountProvider")
    val fromAmountProvider: String?,
)