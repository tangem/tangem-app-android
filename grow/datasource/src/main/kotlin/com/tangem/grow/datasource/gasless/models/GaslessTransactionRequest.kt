package com.tangem.grow.datasource.gasless.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Request body for gasless transaction submission.
 * Represents complete transaction with fee delegation metadata.
 */
@Serializable
@JsonClass(generateAdapter = true)
data class GaslessTransactionRequest(
    @Json(name = "gaslessTransaction")
    val gaslessTransaction: GaslessTransactionData,

    @Json(name = "signature")
    val signature: String,

    @Json(name = "userAddress")
    val userAddress: String,

    @Json(name = "chainId")
    val chainId: Int,

    @SerialName("eip7702auth")
    @Json(name = "eip7702auth")
    val eip7702Auth: Eip7702AuthorizationDTO? = null,
)

@Serializable
@JsonClass(generateAdapter = true)
data class GaslessTransactionData(
    @Json(name = "transaction")
    val transaction: TransactionData,

    @Json(name = "fee")
    val fee: FeeData,

    @Json(name = "nonce")
    val nonce: String,
)

@Serializable
@JsonClass(generateAdapter = true)
data class TransactionData(
    @Json(name = "to")
    val to: String,

    @Json(name = "value")
    val value: String,

    @Json(name = "gasLimit")
    val gasLimit: String? = null,

    @Json(name = "data")
    val data: String,
)

@Serializable
@JsonClass(generateAdapter = true)
data class FeeData(
    @Json(name = "feeToken")
    val feeToken: String,

    @Json(name = "maxTokenFee")
    val maxTokenFee: String,

    @Json(name = "coinPriceInToken")
    val coinPriceInToken: String,

    @Json(name = "feeTransferGasLimit")
    val feeTransferGasLimit: String,

    @Json(name = "baseGas")
    val baseGas: String,

    @Json(name = "feeReceiver")
    val feeReceiver: String,
)

/**
 * EIP-7702 authorization for account abstraction.
 * Optional field, used only when EOA delegation is required.
 */
@Serializable
@JsonClass(generateAdapter = true)
data class Eip7702AuthorizationDTO(
    @Json(name = "chainId")
    val chainId: Int,

    @Json(name = "address")
    val address: String,

    @Json(name = "nonce")
    val nonce: String,

    @Json(name = "yParity")
    val yParity: Int,

    @Json(name = "r")
    val r: String,

    @Json(name = "s")
    val s: String,
)