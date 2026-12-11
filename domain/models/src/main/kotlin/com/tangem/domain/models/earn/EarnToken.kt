package com.tangem.domain.models.earn

import kotlinx.serialization.Serializable

/**
 * Model of earn token.
 * @param apy - fraction of earning (0.021 is 2.1 %), null while a vault's curator has not published it
 * @param networkId - id of network
 * @param rewardType - apr or apy
 * @param type - staking, yield or vault
 * @param tokenSymbol - symbol of token (ex. "ATOM")
 * @param tokenName - name of token (ex. "Cosmos Hub")
 * @param tokenId - id of token (ex. "cosmos")
 * @param tokenAddress - address of contract
 * @param vault - the vault behind a [EarnType.VAULT] row; null for Lending on Aave, the backend's only vault item
 */
@Serializable
data class EarnToken(
    val apy: String?,
    val networkId: String,
    val rewardType: EarnRewardType,
    val type: EarnType,
    val tokenId: String,
    val tokenSymbol: String,
    val tokenName: String,
    val tokenAddress: String?,
    val decimalCount: Int?,
    val vault: EarnTokenVault? = null,
)

/** @param productId the Earn product that opens this vault */
@Serializable
data class EarnTokenVault(
    val vaultId: String,
    val productId: EarnProductId,
    val name: String,
    val risk: EarnVaultRisk,
    val isGauntlet: Boolean,
)

enum class EarnRewardType {
    APR, APY
}

enum class EarnType {
    STAKING, YIELD, VAULT
}