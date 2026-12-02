package com.tangem.grow.datasource.stakekit.models.request

import kotlinx.serialization.KeepGeneratedSerializer
import kotlinx.serialization.ExperimentalSerializationApi
import com.tangem.core.remote.json.StrictEnumSerializer
import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.grow.datasource.stakekit.models.request.ConstructTransactionRequestBody.GasArgs
import com.tangem.grow.datasource.stakekit.models.response.model.BalanceDTO
import com.tangem.grow.datasource.stakekit.models.response.model.TokenDTO
import com.tangem.domain.staking.model.action.StakingActionType
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class PendingActionRequestBody(
    @Json(name = "type")
    val type: StakingActionType,
    @Json(name = "integrationId")
    val integrationId: String,
    @Json(name = "passthrough")
    val passthrough: String,
    @Json(name = "args")
    val args: ActionRequestBodyArgs,
    @Json(name = "gasArgs")
    val gasArgs: GasArgs? = null, // used only in estimate_gas request
)

@Serializable
@JsonClass(generateAdapter = true)
data class ActionRequestBody(
    @Json(name = "integrationId")
    val integrationId: String,
    @Json(name = "addresses")
    val addresses: Address,
    @Json(name = "args")
    val args: ActionRequestBodyArgs,
    @Json(name = "referralCode")
    val referralCode: String? = null,
    @Json(name = "gasArgs")
    val gasArgs: GasArgs? = null, // used only in estimate_gas request
)

@Serializable
@JsonClass(generateAdapter = true)
@Suppress("BooleanPropertyNaming")
data class ActionRequestBodyArgs(
    @Json(name = "amount")
    val amount: String,
    @Json(name = "validatorAddress")
    val validatorAddress: String? = null,
    @Json(name = "validatorAddresses")
    val validatorAddresses: List<String>? = null,
    @Json(name = "providerId")
    val providerId: String? = null,
    @Json(name = "duration")
    val duration: String? = null,
    @Json(name = "nfts")
    val nfts: List<BalanceDTO.PendingAction.PendingActionArgs.Nft>? = null,
    @Json(name = "ledgerWalletAPICompatible")
    val ledgerWalletAPICompatible: Boolean? = null,
    @Json(name = "tronResource")
    val tronResource: TronResource? = null,
    @Json(name = "signatureVerification")
    val signatureVerification: SignatureVerification? = null,
    @Json(name = "inputToken")
    val inputToken: TokenDTO? = null,
)

@Serializable
@JsonClass(generateAdapter = true)
data class SignatureVerification(
    @Json(name = "message")
    val message: String,
    @Json(name = "signed")
    val signed: String,
)

@OptIn(ExperimentalSerializationApi::class)
@KeepGeneratedSerializer
@Serializable(with = TronResource.Serializer::class)
@JsonClass(generateAdapter = false)
enum class TronResource {
    @Json(name = "ENERGY")
    ENERGY,

    @Json(name = "BANDWIDTH")
    BANDWIDTH,
    ;

    object Serializer : StrictEnumSerializer<TronResource>(generatedSerializer())
}