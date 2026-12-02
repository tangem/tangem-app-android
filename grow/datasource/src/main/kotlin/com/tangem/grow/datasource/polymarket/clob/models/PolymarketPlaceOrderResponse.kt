package com.tangem.grow.datasource.polymarket.clob.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketPlaceOrderResponse(
    @SerialName("success") @Json(name = "success") val isSuccess: Boolean,
    @SerialName("orderID") @Json(name = "orderID") val orderId: String?,
    @Json(name = "status") val status: String?,
    @Json(name = "makingAmount") val makingAmount: String?,
    @Json(name = "takingAmount") val takingAmount: String?,
    @SerialName("transactionsHashes") @Json(name = "transactionsHashes") val transactionHashes: List<String>?,
    @SerialName("errorMsg") @Json(name = "errorMsg") val errorMessage: String?,
)