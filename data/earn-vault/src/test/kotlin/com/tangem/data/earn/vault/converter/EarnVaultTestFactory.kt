package com.tangem.data.earn.vault.converter

import com.tangem.domain.earn.vault.models.EarnVaultCurator
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultPosition
import com.tangem.domain.earn.vault.models.EarnVaultRisk
import com.tangem.domain.earn.vault.models.EarnVaultToken
import com.tangem.grow.datasource.earnvault.models.EarnVaultChainFamilyDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultCuratorDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultMarketDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultMoneyDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPositionDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultRiskDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTokenDto
import kotlinx.datetime.Instant
import java.math.BigDecimal
import kotlin.time.Duration

internal object EarnVaultTestFactory {

    const val AS_OF = "2026-11-23T10:00:00Z"

    fun createMarket(
        vaultId: String = "gteth",
        networkId: String = "ethereum",
        contractAddress: String? = null,
        decimals: Int = 18,
    ) = EarnVaultMarket(
        id = EarnVaultMarketId(vaultId = vaultId, networkId = networkId),
        name = vaultId,
        risk = EarnVaultRisk.LOW,
        token = EarnVaultToken(symbol = "ETH", contractAddress = contractAddress, decimals = decimals),
        vaultAddress = "0xvault",
        isWrapNative = contractAddress == null,
        wrappedTokenAddress = null,
        wrapGasLimit = null,
        unwrapGasLimit = null,
        isGaslessDeposits = false,
        isApprovalResetRequired = false,
        currentApy = BigDecimal("0.05"),
        projectionApy = BigDecimal("0.05"),
        performanceFee = BigDecimal.ZERO,
        managementFee = BigDecimal.ZERO,
        curator = EarnVaultCurator(name = "Curator", url = "https://curator"),
        description = "",
        auditReportUrl = "",
        withdrawalPeriod = Duration.ZERO,
        unitLock = Duration.ZERO,
        isDepositsEnabled = true,
        isWithdrawalsEnabled = true,
        asOf = Instant.parse(AS_OF),
        isStale = false,
    )

    @Suppress("LongParameterList")
    fun createPositionDto(
        vaultId: String = "gteth",
        network: String = "ethereum",
        balance: String = "0",
        pendingWithdraw: String = "0",
        earned: String = "0",
        wrappedOwed: String = "0",
        unitsLockedUntil: String? = null,
        isStale: Boolean = false,
        isEarnedStale: Boolean = false,
    ) = EarnVaultPositionDto(
        vaultId = vaultId,
        network = network,
        balance = money(balance),
        pendingWithdraw = money(pendingWithdraw),
        earned = money(earned),
        wrappedOwed = money(wrappedOwed),
        unitsLockedUntil = unitsLockedUntil,
        asOf = AS_OF,
        isStale = isStale,
        isEarnedStale = isEarnedStale,
    )

    fun createPosition(vaultId: String = "gteth", zero: BigDecimal = BigDecimal("0E-18")) = EarnVaultPosition(
        marketId = EarnVaultMarketId(vaultId = vaultId, networkId = "ethereum"),
        balance = zero,
        pendingWithdraw = zero,
        earned = zero,
        wrappedOwed = zero,
        unitsLockedUntil = null,
        asOf = Instant.parse(AS_OF),
        isStale = false,
        isEarnedStale = false,
    )

    fun createMarketDto(
        vaultId: String = "gteth",
        chainFamily: EarnVaultChainFamilyDto = EarnVaultChainFamilyDto.EVM,
        asOf: String = AS_OF,
    ) = EarnVaultMarketDto(
        vaultId = vaultId,
        name = vaultId,
        risk = EarnVaultRiskDto.LOW,
        network = "ethereum",
        chainFamily = chainFamily,
        chainId = 1,
        token = EarnVaultTokenDto(symbol = "ETH", address = null, decimals = 18),
        vaultAddress = "0xvault",
        isWrapNative = true,
        wrappedToken = null,
        isGaslessDeposits = false,
        isApprovalResetRequired = false,
        currentApy = BigDecimal("0.05"),
        projectionApy = BigDecimal("0.05"),
        performanceFee = BigDecimal.ZERO,
        managementFee = BigDecimal.ZERO,
        curator = EarnVaultCuratorDto(name = "Curator", url = "https://curator"),
        description = "",
        auditReportUrl = "",
        withdrawalHours = 0,
        unitLockSeconds = 0,
        isDepositsEnabled = true,
        isWithdrawalsEnabled = true,
        asOf = asOf,
        isStale = false,
    )

    private fun money(amount: String) = EarnVaultMoneyDto(amount = amount, usd = "0")
}