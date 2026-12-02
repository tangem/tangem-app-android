package com.tangem.grow.datasource.ethpool.models.response

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Response for GET /api/v1/staking/pool/{network}/vaults
 */
@Serializable
@JsonClass(generateAdapter = true)
data class P2PEthPoolVaultsResponse(
    @Json(name = "network")
    val network: P2PEthPoolNetworkDTO,
    @Json(name = "vaults")
    val vaults: List<P2PEthPoolVaultDTO>,
)

/**
 * Network identifier in P2PEthPool API
 */
@Serializable
@JsonClass(generateAdapter = false)
enum class P2PEthPoolNetworkDTO {
    @SerialName("mainnet")
    @Json(name = "mainnet")
    MAINNET,

    @SerialName("hoodi")
    @Json(name = "hoodi")
    HOODI,
}

@Serializable
@JsonClass(generateAdapter = true)
data class P2PEthPoolVaultDTO(
    @Json(name = "vaultAddress")
    val vaultAddress: String,
    @Json(name = "displayName")
    val displayName: String,
    @Json(name = "apy")
    val apy: SerializedBigDecimal,
    @Json(name = "baseApy")
    val baseApy: SerializedBigDecimal,
    @Json(name = "capacity")
    val capacity: SerializedBigDecimal,
    @Json(name = "totalAssets")
    val totalAssets: SerializedBigDecimal,
    @Json(name = "feePercent")
    val feePercent: SerializedBigDecimal,
    @Json(name = "isPrivate")
    val isPrivate: Boolean,
    @Json(name = "isGenesis")
    val isGenesis: Boolean,
    @Json(name = "isSmoothingPool")
    val isSmoothingPool: Boolean,
    @Json(name = "isErc20")
    val isErc20: Boolean,
    @Json(name = "tokenName")
    val tokenName: String?,
    @Json(name = "tokenSymbol")
    val tokenSymbol: String?,
    @Json(name = "createdAt")
    val createdAt: Long,
)