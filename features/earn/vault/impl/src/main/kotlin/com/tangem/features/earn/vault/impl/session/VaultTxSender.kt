package com.tangem.features.earn.vault.impl.session

import arrow.core.Either
import com.tangem.domain.models.network.Network
import com.tangem.domain.models.wallet.UserWallet
import com.tangem.features.earn.vault.impl.transaction.VaultBatchSender
import com.tangem.features.earn.vault.impl.transaction.VaultGaslessSender
import com.tangem.features.earn.vault.impl.transaction.VaultSendError
import com.tangem.features.earn.vault.impl.transaction.VaultSentTransaction
import javax.inject.Inject

internal class VaultTxSender @Inject constructor(
    private val sender: VaultBatchSender,
    private val gaslessSender: VaultGaslessSender,
) {

    suspend fun send(
        userWallet: UserWallet,
        network: Network,
        plan: VaultPlan,
    ): Either<VaultSendError, List<VaultSentTransaction>> {
        val gaslessFee = plan.gaslessFee
        return if (gaslessFee != null) {
            gaslessSender.send(
                userWallet = userWallet,
                batch = plan.batch,
                transactions = plan.transactions,
                fee = gaslessFee,
            )
        } else {
            sender.send(
                userWallet = userWallet,
                network = network,
                batch = plan.batch,
                transactions = plan.transactions,
            )
        }
    }
}