package com.tangem.datasource.api.tangemTech.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class PushNotificationPreferencesBody(
    @SerialName("transactionEventsEnabled")
    @Json(name = "transactionEventsEnabled")
    val areTransactionEventsEnabled: Boolean,
    @SerialName("offerUpdatesEnabled")
    @Json(name = "offerUpdatesEnabled")
    val areOfferUpdatesEnabled: Boolean,
    @SerialName("priceAlertsEnabled")
    @Json(name = "priceAlertsEnabled")
    val arePriceAlertsEnabled: Boolean,
)