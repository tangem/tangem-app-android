package com.tangem.data.earn.vault.converter

import com.tangem.domain.earn.vault.models.EarnVaultMarketId
import com.tangem.domain.earn.vault.models.EarnVaultPosition
import com.tangem.domain.earn.vault.models.EarnVaultRegistration
import com.tangem.domain.earn.vault.models.EarnVaultSignedStep
import com.tangem.domain.earn.vault.models.EarnVaultStepType
import com.tangem.grow.datasource.earnvault.models.EarnVaultChainFamilyDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultCuratorDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultMarketDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultModeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultMoneyDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPositionDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPositionEntryDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultPrepareResponse
import com.tangem.grow.datasource.earnvault.models.EarnVaultRiskDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultStepDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultStepTypeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTokenDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionErrorCodeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionStatusDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionTypeDto
import kotlinx.datetime.Instant
import java.math.BigDecimal
import java.math.BigInteger

internal object EarnVaultTestFactory {

    const val AS_OF = "2026-11-23T10:00:00Z"

    @Suppress("LongParameterList")
    fun createPositionEntry(
        vaultId: String = "gteth",
        network: String = "ethereum",
        balance: String = "0",
        pendingWithdraw: String = "0",
        earned: String = "0",
        wrappedOwed: String = "0",
        unitsLockedUntil: String? = null,
        isStale: Boolean = false,
        isEarnedStale: Boolean = false,
        asOf: String = AS_OF,
    ) = EarnVaultPositionEntryDto.Readable(
        EarnVaultPositionDto(
            vaultId = vaultId,
            network = network,
            balance = money(balance),
            pendingWithdraw = money(pendingWithdraw),
            earned = money(earned),
            wrappedOwed = money(wrappedOwed),
            unitsLockedUntil = unitsLockedUntil,
            asOf = asOf,
            isStale = isStale,
            isEarnedStale = isEarnedStale,
        ),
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
        decimals: Int = 18,
    ) = EarnVaultMarketDto(
        vaultId = vaultId,
        name = vaultId,
        risk = EarnVaultRiskDto.LOW,
        network = "ethereum",
        chainFamily = chainFamily,
        chainId = 1,
        token = EarnVaultTokenDto(symbol = "ETH", address = null, decimals = decimals),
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

    const val VALID_ADDRESS = "0xdAC17F958D2ee523a2206206994597C13D831ec7"
    const val VALID_CALL_DATA = "0x095ea7b3aabb"

    fun createPrepareResponse(
        batchId: String = "batch-1",
        mode: EarnVaultModeDto = EarnVaultModeDto.INSTANT,
        steps: List<EarnVaultStepDto> = listOf(createStepDto()),
    ) = EarnVaultPrepareResponse(batchId = batchId, mode = mode, steps = steps)

    @Suppress("LongParameterList")
    fun createStepDto(
        index: Int = 0,
        chainFamily: EarnVaultChainFamilyDto = EarnVaultChainFamilyDto.EVM,
        type: EarnVaultStepTypeDto = EarnVaultStepTypeDto.DEPOSIT,
        to: String = VALID_ADDRESS,
        data: String = VALID_CALL_DATA,
        value: String = "0",
        gasLimit: String = "100000",
        chainId: Int = 1,
    ) = EarnVaultStepDto(
        index = index,
        chainFamily = chainFamily,
        type = type,
        to = to,
        data = data,
        value = value,
        gasLimit = gasLimit,
        chainId = chainId,
    )

    private fun money(amount: String) = EarnVaultMoneyDto(amount = amount, usd = "0")

    fun createSignedStep(
        type: EarnVaultStepType = EarnVaultStepType.DEPOSIT,
        txHash: String = "0x02",
        rawTransaction: String = "0xa2",
        nonce: BigInteger = BigInteger.valueOf(5),
    ) = EarnVaultSignedStep(type = type, txHash = txHash, rawTransaction = rawTransaction, nonce = nonce)

    fun createRegistration(
        transactions: List<EarnVaultSignedStep> = listOf(
            createSignedStep(
                type = EarnVaultStepType.APPROVE,
                txHash = "0x01",
                rawTransaction = "0xa1",
                nonce = BigInteger.valueOf(4),
            ),
            createSignedStep(),
        ),
    ) = EarnVaultRegistration.Signed(
        marketId = EarnVaultMarketId(vaultId = "gteth", networkId = "ethereum"),
        address = VALID_ADDRESS,
        batchId = "batch-1",
        transactions = transactions,
    )

    @Suppress("LongParameterList")
    fun createTransactionDto(
        id: String = "tx-1",
        txHash: String? = "0x02",
        type: EarnVaultTransactionTypeDto = EarnVaultTransactionTypeDto.DEPOSIT,
        amount: String = "1",
        receivedAmount: String? = null,
        status: EarnVaultTransactionStatusDto = EarnVaultTransactionStatusDto.SUBMITTED,
        submittedAt: String = AS_OF,
        confirmedAt: String? = null,
        completedAt: String? = null,
        expectedBy: String? = null,
        errorCode: EarnVaultTransactionErrorCodeDto? = null,
        settlementTxHash: String? = null,
        withdrawMode: EarnVaultModeDto? = null,
    ) = EarnVaultTransactionDto(
        id = id,
        vaultId = "gteth",
        network = "ethereum",
        type = type,
        amount = amount,
        receivedAmount = receivedAmount,
        status = status,
        txHash = txHash,
        submittedAt = submittedAt,
        confirmedAt = confirmedAt,
        completedAt = completedAt,
        expectedBy = expectedBy,
        errorCode = errorCode,
        settlementTxHash = settlementTxHash,
        withdrawMode = withdrawMode,
    )
}