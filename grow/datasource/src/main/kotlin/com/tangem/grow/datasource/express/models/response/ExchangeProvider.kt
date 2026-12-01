package com.tangem.grow.datasource.express.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class ExchangeProvider(
    @Json(name = "id")
    val id: String,

    @Json(name = "name")
    val name: String,

    @Json(name = "type")
    val type: ExchangeProviderType,

    @SerialName("imageLarge")
    @Json(name = "imageLarge")
    val imageLargeUrl: String,

    @SerialName("imageSmall")
    @Json(name = "imageSmall")
    val imageSmallUrl: String,

    @Json(name = "termsOfUse")
    val termsOfUse: String?,

    @Json(name = "privacyPolicy")
    val privacyPolicy: String?,

    @SerialName("recommended")
    @Json(name = "recommended")
    val isRecommended: Boolean = false,

    @Json(name = "slippage")
    val slippage: SerializedBigDecimal?,

    @SerialName("exchangeOnlyWithinSingleAddress")
    @Json(name = "exchangeOnlyWithinSingleAddress")
    val isExchangeOnlyWithinSingleAddress: Boolean = false,

    @Json(name = "isExtraIdSupported")
    val isExtraIdSupported: Boolean = false,

    @Json(name = "isCustomSlippageSupported")
    val isCustomSlippageSupported: Boolean = false,
)

@Serializable
@JsonClass(generateAdapter = false)
enum class ExchangeProviderType {
    @SerialName("dex")
    @Json(name = "dex")
    DEX,

    @SerialName("cex")
    @Json(name = "cex")
    CEX,

    @SerialName("dex-bridge")
    @Json(name = "dex-bridge")
    DEX_BRIDGE,

    @SerialName("onramp")
    @Json(name = "onramp")
    ONRAMP,
}