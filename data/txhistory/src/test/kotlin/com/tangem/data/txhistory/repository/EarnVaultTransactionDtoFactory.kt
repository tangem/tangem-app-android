package com.tangem.data.txhistory.repository

import com.tangem.grow.datasource.earnvault.models.EarnVaultModeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionErrorCodeDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionStatusDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionStepDto
import com.tangem.grow.datasource.earnvault.models.EarnVaultTransactionTypeDto

@Suppress("LongParameterList")
internal fun createEarnVaultTransactionDto(
    id: String = "d1",
    vaultId: String = "gteth",
    network: String = "ethereum",
    type: EarnVaultTransactionTypeDto = EarnVaultTransactionTypeDto.DEPOSIT,
    amount: String = "1",
    receivedAmount: String? = null,
    status: EarnVaultTransactionStatusDto = EarnVaultTransactionStatusDto.COMPLETED,
    txHash: String? = "0x$id",
    submittedAt: String = "2026-11-27T10:00:00.000Z",
    confirmedAt: String? = null,
    completedAt: String? = null,
    expectedBy: String? = null,
    errorCode: EarnVaultTransactionErrorCodeDto? = null,
    steps: List<EarnVaultTransactionStepDto>? = null,
    settlementTxHash: String? = null,
    withdrawMode: EarnVaultModeDto? = null,
    updatedAt: String? = null,
) = EarnVaultTransactionDto(
    id = id,
    vaultId = vaultId,
    network = network,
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
    steps = steps,
    settlementTxHash = settlementTxHash,
    withdrawMode = withdrawMode,
    updatedAt = updatedAt,
)