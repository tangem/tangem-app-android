package com.tangem.grow.datasource.express.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.grow.datasource.express.models.request.LeastTokenInfo
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class SwapPair(
    @Json(name = "from")
    val from: LeastTokenInfo,

    @Json(name = "to")
    val to: LeastTokenInfo,

    @Json(name = "providers")
    val providers: List<SwapPairProvider>,

)

@Serializable
@JsonClass(generateAdapter = true)
data class SwapPairProvider(
    @Json(name = "providerId")
    val providerId: String,

    @Json(name = "rateTypes")
    val rateTypes: List<RateType>,
) {
    fun hasOnlyFixedRateType(): Boolean {
        return rateTypes.isNotEmpty() && rateTypes.all { it == RateType.FIXED }
    }
}

@Serializable
@JsonClass(generateAdapter = false)
enum class RateType {
    @SerialName("float")
    @Json(name = "float")
    FLOAT,

    @SerialName("fixed")
    @Json(name = "fixed")
    FIXED,
}