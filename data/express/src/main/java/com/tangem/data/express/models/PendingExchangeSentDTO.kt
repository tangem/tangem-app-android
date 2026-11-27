package com.tangem.data.express.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.grow.datasource.express.models.request.ExchangeSentRequestBody

@JsonClass(generateAdapter = true)
internal data class PendingExchangeSentDTO(
    @Json(name = "userWalletId") val userWalletId: String,
    @Json(name = "request") val request: ExchangeSentRequestBody,
)