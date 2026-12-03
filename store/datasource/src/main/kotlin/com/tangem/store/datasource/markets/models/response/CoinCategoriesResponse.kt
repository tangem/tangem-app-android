package com.tangem.store.datasource.markets.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class CoinCategoriesResponse(
    @Json(name = "categories") val categories: List<Category>,
) {

    /**
     * Coin category
     *
     * @param id          category id
     * @param code        stable machine-readable key, e.g. `stocks`, `commodities`
     * @param displayName name to show when no localized name is available
     * @param tokensCount total number of coins in the category
     * @param isRestricted category is region-restricted for the current user
     * @param sectors     sub-groups of the category; empty when the category has none
     */
    @Serializable
    @JsonClass(generateAdapter = true)
    data class Category(
        @Json(name = "id") val id: String,
        @Json(name = "code") val code: String,
        @Json(name = "displayName") val displayName: String,
        @Json(name = "displayOrder") val displayOrder: Int,
        @Json(name = "tokensCount") val tokensCount: Int,
        @SerialName("restricted") @Json(name = "restricted") val isRestricted: Boolean = false,
        @SerialName("visible") @Json(name = "visible") val isVisible: Boolean,
        @Json(name = "sectors") val sectors: List<Sector> = emptyList(),
    ) {

        /**
         * Sector of a [Category]
         *
         * @param id           sector id
         * @param code         stable machine-readable key, e.g. `technology`
         * @param displayName  name to show when no localized name is available
         * @param displayOrder curated position of the sector within its category
         * @param tokensCount  number of coins in the sector
         */
        @Serializable
        @JsonClass(generateAdapter = true)
        data class Sector(
            @Json(name = "id") val id: String,
            @Json(name = "code") val code: String = "",
            @Json(name = "displayName") val displayName: String,
            // unknown order sinks to the end instead of failing the parse of every category
            @Json(name = "displayOrder") val displayOrder: Int = Int.MAX_VALUE,
            @Json(name = "tokensCount") val tokensCount: Int,
        )
    }
}