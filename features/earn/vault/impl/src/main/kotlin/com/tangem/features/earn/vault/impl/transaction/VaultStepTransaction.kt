package com.tangem.features.earn.vault.impl.transaction

import com.tangem.blockchain.common.TransactionData
import com.tangem.domain.earn.vault.models.EarnVaultStepType

internal data class VaultStepTransaction(
    val type: EarnVaultStepType,
    val transaction: TransactionData.Uncompiled,
)