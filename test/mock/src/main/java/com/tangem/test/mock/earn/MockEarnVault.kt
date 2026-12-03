package com.tangem.test.mock.earn

import com.tangem.domain.earn.vault.models.EarnVaultCurator
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultRisk
import com.tangem.domain.earn.vault.models.EarnVaultToken
import com.tangem.domain.txhistory.model.EarnVaultOperation
import kotlinx.datetime.Instant
import java.math.BigDecimal
import kotlin.time.Duration

object MockEarnVault {

    @Suppress("LongParameterList")
    fun createMarket(
        vaultId: String = "gteth",
        name: String = vaultId,
        networkId: String = "ethereum",
        contractAddress: String? = null,
        decimals: Int = 18,
        isWrapNative: Boolean = contractAddress == null,
        currentApy: BigDecimal? = BigDecimal("0.05"),
        projectionApy: BigDecimal? = BigDecimal("0.05"),
        performanceFee: BigDecimal = BigDecimal.ZERO,
        managementFee: BigDecimal = BigDecimal.ZERO,
        risk: EarnVaultRisk = EarnVaultRisk.LOW,
        description: String = "",
        auditReportUrl: String = "",
        withdrawalPeriod: Duration = Duration.ZERO,
        unitLock: Duration = Duration.ZERO,
        isDepositsEnabled: Boolean = true,
        isWithdrawalsEnabled: Boolean = true,
        asOf: Instant = Instant.parse("2026-11-23T10:00:00Z"),
        isStale: Boolean = false,
    ) = EarnVaultMarket(
        id = EarnVaultMarketId(vaultId = vaultId, networkId = networkId),
        name = name,
        risk = risk,
        token = EarnVaultToken(symbol = "ETH", contractAddress = contractAddress, decimals = decimals),
        vaultAddress = "0xvault",
        isWrapNative = isWrapNative,
        wrappedTokenAddress = null,
        wrapGasLimit = null,
        unwrapGasLimit = null,
        isGaslessDeposits = false,
        isApprovalResetRequired = false,
        currentApy = currentApy,
        projectionApy = projectionApy,
        performanceFee = performanceFee,
        managementFee = managementFee,
        curator = EarnVaultCurator(name = "Curator", url = "https://curator"),
        description = description,
        auditReportUrl = auditReportUrl,
        withdrawalPeriod = withdrawalPeriod,
        unitLock = unitLock,
        isDepositsEnabled = isDepositsEnabled,
        isWithdrawalsEnabled = isWithdrawalsEnabled,
        asOf = asOf,
        isStale = isStale,
    )

    @Suppress("LongParameterList")
    fun createEarnVaultOperation(
        id: String = "operation-1",
        vaultId: String = "gteth",
        type: EarnVaultOperation.Type = EarnVaultOperation.Type.DEPOSIT,
        status: EarnVaultOperation.Status = EarnVaultOperation.Status.COMPLETED,
        amount: BigDecimal = BigDecimal.ONE,
        receivedAmount: BigDecimal? = null,
        txHash: String? = "0xmain",
        stepTxHashes: List<String> = emptyList(),
        settlementTxHash: String? = null,
        isQueued: Boolean = false,
        submittedAtMillis: Long = 0L,
        expectedByMillis: Long? = null,
    ) = EarnVaultOperation(
        id = id,
        vaultId = vaultId,
        type = type,
        status = status,
        amount = amount,
        receivedAmount = receivedAmount,
        txHash = txHash,
        stepTxHashes = stepTxHashes,
        settlementTxHash = settlementTxHash,
        isQueued = isQueued,
        submittedAtMillis = submittedAtMillis,
        expectedByMillis = expectedByMillis,
    )
}