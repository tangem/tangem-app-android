package com.tangem.features.earn.vault.impl.transaction

import com.tangem.blockchain.common.Blockchain
import com.tangem.domain.earn.vault.models.EarnVaultDepositPreparation
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultWithdrawPreparation

/** A batch that passed [VaultBatchVerifier]; [owner] is the address it was prepared for */
internal sealed interface VerifiedVaultBatch {

    val market: EarnVaultMarket
    val blockchain: Blockchain
    val owner: String

    data class Deposit(
        val preparation: EarnVaultDepositPreparation,
        override val market: EarnVaultMarket,
        override val blockchain: Blockchain,
        override val owner: String,
    ) : VerifiedVaultBatch

    data class Withdrawal(
        val preparation: EarnVaultWithdrawPreparation,
        override val market: EarnVaultMarket,
        override val blockchain: Blockchain,
        override val owner: String,
    ) : VerifiedVaultBatch
}