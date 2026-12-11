package com.tangem.test.mock.earn

import com.tangem.domain.models.earn.EarnProductId
import com.tangem.domain.models.earn.EarnRewardType
import com.tangem.domain.models.earn.EarnToken
import com.tangem.domain.models.earn.EarnTokenVault
import com.tangem.domain.models.earn.EarnType
import com.tangem.domain.models.earn.EarnVaultRisk

/** Earn fixtures, every argument defaulted so a test states only what it is about. */
object MockEarn {

    fun yieldToken(apy: String = "0.092", networkId: String = "ethereum", tokenSymbol: String = "USDT") = earnToken(
        apy = apy,
        networkId = networkId,
        tokenSymbol = tokenSymbol,
    )

    fun earnToken(
        type: EarnType = EarnType.YIELD,
        apy: String? = "0.092",
        networkId: String = "ethereum",
        tokenSymbol: String = "USDT",
        tokenName: String = tokenSymbol,
        tokenAddress: String? = "0xTokenAbC",
        decimalCount: Int? = 6,
        vault: EarnTokenVault? = null,
    ) = EarnToken(
        apy = apy,
        networkId = networkId,
        rewardType = EarnRewardType.APY,
        type = type,
        tokenId = tokenSymbol.lowercase(),
        tokenSymbol = tokenSymbol,
        tokenName = tokenName,
        tokenAddress = tokenAddress,
        decimalCount = decimalCount,
        vault = vault,
    )

    fun earnTokenVault(
        vaultId: String = "gauntlet-weth-core",
        name: String = "Gauntlet WETH Core",
        risk: EarnVaultRisk = EarnVaultRisk.MEDIUM,
        isGauntlet: Boolean = true,
        productId: EarnProductId = EarnProductId.offer(productKey = "vault", variant = vaultId),
    ) = EarnTokenVault(vaultId = vaultId, productId = productId, name = name, risk = risk, isGauntlet = isGauntlet)
}