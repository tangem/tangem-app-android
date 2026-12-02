package com.tangem.features.earn.vault.impl.transaction

import com.tangem.blockchain.common.Blockchain
import com.tangem.domain.earn.vault.models.EarnVaultDepositPreparation
import com.tangem.domain.earn.vault.models.EarnVaultMarket
import com.tangem.domain.earn.vault.models.EarnVaultWithdrawPreparation
import java.math.BigDecimal

/** A batch that passed [VaultBatchVerifier]; [owner] is the address it was prepared for */
internal sealed interface VerifiedVaultBatch {

    val market: EarnVaultMarket
    val blockchain: Blockchain
    val owner: String
    val batchId: String

    data class Deposit(
        val preparation: EarnVaultDepositPreparation,
        override val market: EarnVaultMarket,
        override val blockchain: Blockchain,
        override val owner: String,
    ) : VerifiedVaultBatch {

        override val batchId: String get() = preparation.batch.batchId
    }

    data class Withdrawal(
        val preparation: EarnVaultWithdrawPreparation,
        override val market: EarnVaultMarket,
        override val blockchain: Blockchain,
        override val owner: String,
    ) : VerifiedVaultBatch {

        override val batchId: String get() = preparation.batch.batchId
    }

    /** The app builds the only step itself, so nothing comes from the backend to verify; [amount] is in the coin */
    data class Unwrap(
        override val market: EarnVaultMarket,
        override val blockchain: Blockchain,
        override val owner: String,
        override val batchId: String,
        val amount: BigDecimal,
    ) : VerifiedVaultBatch
}