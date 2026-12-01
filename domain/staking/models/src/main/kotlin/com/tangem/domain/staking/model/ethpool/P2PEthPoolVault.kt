package com.tangem.domain.staking.model.ethpool

import com.tangem.domain.models.serialization.SerializedBigDecimal
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * P2P.org pooled staking vault information
 * Simplified version for vault list display
 * Analogue of stakekit yield
 */
@Serializable
data class P2PEthPoolVault(
    @SerialName("vaultAddress") val vaultAddress: String,
    @SerialName("displayName") val displayName: String,
    @SerialName("apy") val apy: SerializedBigDecimal,
    @SerialName("baseApy") val baseApy: SerializedBigDecimal,
    @SerialName("capacity") val capacity: SerializedBigDecimal,
    @SerialName("totalAssets") val totalAssets: SerializedBigDecimal,
    @SerialName("feePercent") val feePercent: SerializedBigDecimal,
    @SerialName("isPrivate") val isPrivate: Boolean,
    @SerialName("isGenesis") val isGenesis: Boolean,
    @SerialName("isSmoothingPool") val isSmoothingPool: Boolean,
    @SerialName("isErc20") val isErc20: Boolean,
    @SerialName("tokenName") val tokenName: String?,
    @SerialName("tokenSymbol") val tokenSymbol: String?,
    @SerialName("createdAt") val createdAt: Long,
)