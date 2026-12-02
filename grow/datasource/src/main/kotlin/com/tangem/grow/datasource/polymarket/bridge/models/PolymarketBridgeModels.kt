package com.tangem.grow.datasource.polymarket.bridge.models

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketSupportedAssetsResponse(
    @Json(name = "supportedAssets") val supportedAssets: List<PolymarketSupportedAssetDto>,
)

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketSupportedAssetDto(
    @Json(name = "chainId") val chainId: String,
    @Json(name = "chainName") val chainName: String,
    @Json(name = "token") val token: PolymarketBridgeTokenDto,
    @Json(name = "minCheckoutUsd") val minCheckoutUsd: SerializedBigDecimal? = null,
)

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketBridgeTokenDto(
    @Json(name = "name") val name: String,
    @Json(name = "symbol") val symbol: String,
    @Json(name = "address") val address: String,
    @Json(name = "decimals") val decimals: Int,
)

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketDepositRequest(
    @Json(name = "address") val address: String,
)

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketDepositResponse(
    @Json(name = "address") val address: PolymarketBridgeAddressesDto,
)

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketBridgeAddressesDto(
    @Json(name = "evm") val evm: String,
    @Json(name = "svm") val svm: String? = null,
    @Json(name = "btc") val btc: String? = null,
    @Json(name = "tron") val tron: String? = null,
)

@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketWithdrawAddressRequest(
    @Json(name = "address") val address: String,
    @Json(name = "toChainId") val toChainId: String,
    @Json(name = "toTokenAddress") val toTokenAddress: String,
    @Json(name = "recipientAddr") val recipientAddr: String,
)

/**
 * @param nested the shape the live deposit endpoint answers with
 * @param evm the shape the client guide documents
 */
@Serializable
@JsonClass(generateAdapter = true)
data class PolymarketWithdrawAddressResponse(
    @SerialName("address") @Json(name = "address") val nested: PolymarketBridgeAddressesDto? = null,
    @Json(name = "evm") val evm: String? = null,
)