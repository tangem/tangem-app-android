package com.tangem.grow.datasource.onramp.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class OnrampStatusResponse(
    @Json(name = "txId")
    val txId: String,

    @Json(name = "providerId")
    val providerId: String,

    @Json(name = "payoutAddress")
    val payoutAddress: String,

    @Json(name = "status")
    val status: Status,

    @Json(name = "failReason")
    val failReason: String?,

    @Json(name = "externalTxId")
    val externalTxId: String?,

    @Json(name = "externalTxUrl")
    val externalTxUrl: String?,

    @Json(name = "payoutHash")
    val payoutHash: String?,

    @Json(name = "createdAt")
    val createdAt: String,

    @Json(name = "fromCurrencyCode")
    val fromCurrencyCode: String,

    @Json(name = "fromAmount")
    val fromAmount: String,

    @Json(name = "toContractAddress")
    val toContractAddress: String,

    @Json(name = "toNetwork")
    val toNetwork: String,

    @Json(name = "toDecimals")
    val toDecimals: String,

    @Json(name = "toAmount")
    val toAmount: String?,

    @Json(name = "toActualAmount")
    val toActualAmount: String?,

    @Json(name = "paymentMethod")
    val paymentMethod: String,

    @Json(name = "countryCode")
    val countryCode: String,
)

@Serializable
@JsonClass(generateAdapter = false)
enum class Status {
    @SerialName("created")
    @Json(name = "created")
    Created,

    @SerialName("expired")
    @Json(name = "expired")
    Expired,

    @SerialName("waiting-for-payment")
    @Json(name = "waiting-for-payment")
    WaitingForPayment,

    @SerialName("payment-processing")
    @Json(name = "payment-processing")
    PaymentProcessing,

    @SerialName("verifying")
    @Json(name = "verifying")
    Verifying,

    @SerialName("failed")
    @Json(name = "failed")
    Failed,

    @SerialName("paid")
    @Json(name = "paid")
    Paid,

    @SerialName("sending")
    @Json(name = "sending")
    Sending,

    @SerialName("finished")
    @Json(name = "finished")
    Finished,

    @SerialName("paused")
    @Json(name = "paused")
    Paused,

    @SerialName("refund-in-progress")
    @Json(name = "refund-in-progress")
    RefundInProgress,

    @SerialName("refunded")
    @Json(name = "refunded")
    Refunded,
}