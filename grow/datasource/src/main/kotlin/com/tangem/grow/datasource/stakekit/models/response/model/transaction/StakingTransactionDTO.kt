package com.tangem.grow.datasource.stakekit.models.response.model.transaction

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.grow.datasource.stakekit.models.response.model.NetworkTypeDTO
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class StakingTransactionDTO(
    @Json(name = "id")
    val id: String,
    @Json(name = "network")
    val network: NetworkTypeDTO,
    @Json(name = "status")
    val status: StakingTransactionStatusDTO,
    @Json(name = "type")
    val type: StakingTransactionTypeDTO,
    @Json(name = "hash")
    val hash: String?,
    @Json(name = "signedTransaction")
    val signedTransaction: String?,
    @Json(name = "unsignedTransaction")
    val unsignedTransaction: String?,
    @Json(name = "stepIndex")
    val stepIndex: Int,
    @Json(name = "error")
    val error: String?,
    @Json(name = "gasEstimate")
    val gasEstimate: StakingGasEstimateDTO?,
    @Json(name = "stakeId")
    val stakeId: String?,
    @Json(name = "explorerUrl")
    val explorerUrl: String?,
    @Json(name = "ledgerHwAppId")
    val ledgerHwAppId: String?,
    @Json(name = "isMessage")
    val isMessage: Boolean,
)