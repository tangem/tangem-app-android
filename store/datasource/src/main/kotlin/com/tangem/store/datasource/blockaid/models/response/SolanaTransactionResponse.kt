package com.tangem.store.datasource.blockaid.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class SolanaTransactionResponse(
    @Json(name = "result") val result: SolanaTransactionResult,
)

@Serializable
@JsonClass(generateAdapter = true)
data class SolanaTransactionResult(
    @Json(name = "validation") val validation: SolanaTransactionValidation,
    @Json(name = "simulation") val simulation: SolanaTransactionSimulation? = null,
)

@Serializable
@JsonClass(generateAdapter = true)
data class SolanaTransactionValidation(
    @SerialName("result_type") @Json(name = "result_type") val resultType: String,
    @Json(name = "description") val description: String?,
    @Json(name = "classification") val classification: String? = null,
)

@Serializable
@JsonClass(generateAdapter = true)
data class SolanaTransactionSimulation(
    @SerialName("account_summary") @Json(name = "account_summary") val accountSummary: SolanaTransactionAccountSummary,
    @Json(name = "error") val error: String? = null,
    @SerialName("error_details") @Json(name = "error_details") val errorDetails: String? = null,
)

@Serializable
@JsonClass(generateAdapter = true)
data class SolanaTransactionAccountSummary(
    @SerialName("account_assets_diff")
    @Json(name = "account_assets_diff")
    val accountAssetsDiff: List<SolanaTransactionAssetDiff>,
)

@Serializable
@JsonClass(generateAdapter = true)
data class SolanaTransactionAssetDiff(
    @SerialName("asset_type") @Json(name = "asset_type") val assetType: String,
    @Json(name = "asset") val asset: SolanaTransactionAsset,
    @SerialName("in") @Json(name = "in") val inTransfer: SolanaTransferDetail? = null,
    @SerialName("out") @Json(name = "out") val outTransfer: SolanaTransferDetail? = null,
)

@Serializable
@JsonClass(generateAdapter = true)
data class SolanaTransactionAsset(
    @Json(name = "address") val address: String? = null,
    @Json(name = "symbol") val symbol: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "decimals") val decimals: Int? = null,
    @Json(name = "type") val type: String? = null,
    @SerialName("logo") @Json(name = "logo") val logoUrl: String? = null,
)

@Serializable
@JsonClass(generateAdapter = true)
data class SolanaTransferDetail(
    @SerialName("value") @Json(name = "value") val amount: String? = null,
    @Json(name = "summary") val summary: String? = null,
)