package com.tangem.grow.datasource.express.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedIsoDateTime
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class ExchangeStatusResponse(

    @Json(name = "providerId")
    val providerId: String,

    @Json(name = "status")
    val status: ExchangeStatus,

    @Json(name = "externalTxId")
    val externalTxId: String?,

    @Json(name = "externalTxUrl")
    val externalTxUrl: String?,

    @Json(name = "error")
    val error: ExchangeStatusError?,

    @Json(name = "refundNetwork")
    val refundNetwork: String? = null,

    @Json(name = "refundContractAddress")
    val refundContractAddress: String? = null,

    @Json(name = "createdAt")
    val createdAt: SerializedIsoDateTime? = null,

    @Json(name = "averageDuration")
    val averageDuration: Int? = null,
)

@Serializable
@JsonClass(generateAdapter = false)
enum class ExchangeStatus {

    @SerialName("new")
    @Json(name = "new")
    New,

    @SerialName("waiting")
    @Json(name = "waiting")
    Waiting,

    @SerialName("confirming")
    @Json(name = "confirming")
    Confirming,

    @SerialName("exchanging")
    @Json(name = "exchanging")
    Exchanging,

    @SerialName("sending")
    @Json(name = "sending")
    Sending,

    @SerialName("finished")
    @Json(name = "finished")
    Finished,

    @SerialName("failed")
    @Json(name = "failed")
    Failed,

    @SerialName("refunded")
    @Json(name = "refunded")
    Refunded,

    @SerialName("verifying")
    @Json(name = "verifying")
    Verifying,

    @SerialName("expired")
    @Json(name = "expired")
    Cancelled,

    @SerialName("waiting-tx-hash")
    @Json(name = "waiting-tx-hash")
    WaitingTxHash,

    @SerialName("tx-failed")
    @Json(name = "tx-failed")
    TxFailed,

    @SerialName("paused")
    @Json(name = "paused")
    Paused,

    @SerialName("unknown")
    @Json(name = "unknown")
    Unknown,
}

@Serializable
@JsonClass(generateAdapter = true)
data class ExchangeStatusError(
    @Json(name = "code")
    val code: Int,

    @Json(name = "description")
    val description: String,
)