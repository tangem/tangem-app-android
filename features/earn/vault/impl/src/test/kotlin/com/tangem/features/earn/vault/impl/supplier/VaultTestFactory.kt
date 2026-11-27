package com.tangem.features.earn.vault.impl.supplier

import com.tangem.domain.earn.vault.models.EarnVaultCurator
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultPosition
import com.tangem.domain.earn.vault.models.EarnVaultRisk
import com.tangem.domain.earn.vault.models.EarnVaultToken
import com.tangem.domain.models.StatusSource
import com.tangem.domain.models.currency.CryptoCurrency
import kotlinx.datetime.Instant
import java.math.BigDecimal
import kotlin.time.Duration

internal object VaultTestFactory {

    const val ETHEREUM = "ethereum"

    fun createMarket(
        vaultId: String = "gteth",
        networkId: String = ETHEREUM,
        contractAddress: String? = null,
        isWrapNative: Boolean = contractAddress == null,
    ) = EarnVaultMarket(
        id = EarnVaultMarketId(vaultId = vaultId, networkId = networkId),
        name = vaultId,
        risk = EarnVaultRisk.LOW,
        token = EarnVaultToken(symbol = "ETH", contractAddress = contractAddress, decimals = 18),
        vaultAddress = "0xvault",
        isWrapNative = isWrapNative,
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
        asOf = Instant.parse("2026-11-23T10:00:00Z"),
        isStale = false,
    )

    fun createPosition(
        vaultId: String = "gteth",
        balance: BigDecimal = BigDecimal.ONE,
        pendingWithdraw: BigDecimal = BigDecimal.ZERO,
        isStale: Boolean = false,
    ) = EarnVaultPosition(
        marketId = EarnVaultMarketId(vaultId = vaultId, networkId = ETHEREUM),
        balance = balance,
        pendingWithdraw = pendingWithdraw,
        earned = BigDecimal.ZERO,
        wrappedOwed = BigDecimal.ZERO,
        unitsLockedUntil = null,
        asOf = Instant.parse("2026-11-23T10:00:00Z"),
        isStale = isStale,
        isEarnedStale = isStale,
    )

    fun createMarketState(
        currency: CryptoCurrency,
        vaultId: String = "gteth",
        position: VaultPositionState = VaultPositionState.None,
        source: StatusSource = StatusSource.ACTUAL,
    ) = VaultMarketState(
        currency = currency,
        market = createMarket(vaultId = vaultId),
        address = "0xaddress",
        balance = null,
        fiatRate = null,
        hasPendingTx = false,
        position = position,
        source = source,
    )
}