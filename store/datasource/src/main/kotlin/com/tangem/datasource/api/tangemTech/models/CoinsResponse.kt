@file:Suppress("BooleanPropertyNaming")

package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class CoinsResponse(
    @Json(name = "imageHost") val imageHost: String?,
    @Json(name = "coins") val coins: List<Coin>,
    @Json(name = "total") val total: Int,
) {

    @Serializable
    @JsonClass(generateAdapter = true)
    @Suppress("BooleanPropertyNaming")
    data class Coin(
        @Json(name = "id") val id: String,
        @Json(name = "name") val name: String,
        @Json(name = "symbol") val symbol: String,
        @Json(name = "active") val active: Boolean,
        @Json(name = "networks") val networks: List<Network> = emptyList(),
    ) {

        @Serializable
        @JsonClass(generateAdapter = true)
        data class Network(
            @Json(name = "networkId") val networkId: String,
            @Json(name = "contractAddress") val contractAddress: String? = null,
            @Json(name = "decimalCount") val decimalCount: SerializedBigDecimal? = null,
            @Json(name = "exchangeable") val exchangeable: Boolean? = false,
            @Json(name = "featured") val featured: Boolean? = false,
            @Json(name = "popular") val popular: Boolean? = false,
        )
    }
}