package com.tangem.grow.datasource.moonpay

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import retrofit2.http.GET
import retrofit2.http.Query
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

interface MoonPayApi {

    @GET("v4/ip_address/")
    suspend fun getUserStatus(@Query("apiKey") moonPayApiKey: String): MoonPayUserStatus

    @GET("v3/currencies/")
    suspend fun getCurrencies(@Query("apiKey") moonPayApiKey: String): List<MoonPayCurrencies>
}

@Serializable
@JsonClass(generateAdapter = true)
data class MoonPayUserStatus(
    @Json(name = "isBuyAllowed")
    val isBuyAllowed: Boolean,
    @Json(name = "isSellAllowed")
    val isSellAllowed: Boolean,
    @SerialName("isAllowed")
    @Json(name = "isAllowed")
    val isMoonpayAllowed: Boolean,
    @SerialName("alpha3")
    @Json(name = "alpha3")
    val countryCode: String,
    @SerialName("state")
    @Json(name = "state")
    val stateCode: String,
)

@Serializable
@Suppress("BooleanPropertyNaming")
@JsonClass(generateAdapter = true)
data class MoonPayCurrencies(
    @Json(name = "type") val type: String,
    @Json(name = "code") val code: String,
    @Json(name = "supportsLiveMode") val supportsLiveMode: Boolean = false,
    @Json(name = "isSuspended") val isSuspended: Boolean = true,
    @Json(name = "isSupportedInUS") val isSupportedInUS: Boolean = false,
    @Json(name = "isSellSupported") val isSellSupported: Boolean = false,
    @Json(name = "notAllowedUSStates") val notAllowedUSStates: List<String> = emptyList(),
    @Json(name = "metadata") val metadata: MoonPayCurrenciesMetadata? = null,
)

@Serializable
@JsonClass(generateAdapter = true)
data class MoonPayCurrenciesMetadata(
    @Json(name = "contractAddress") val contractAddress: String?,
    @Json(name = "networkCode") val networkCode: String?,
)