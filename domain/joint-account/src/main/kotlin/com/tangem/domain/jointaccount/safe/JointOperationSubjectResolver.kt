package com.tangem.domain.jointaccount.safe

import com.tangem.domain.jointaccount.model.JointAccount
import com.tangem.domain.jointaccount.model.JointOperation
import com.tangem.domain.jointaccount.model.JointOperationSubject
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.verifier.JointOperationDisplayGate
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.network.Network

/**
 * What an operation awaiting signatures does, for the places that list such operations: a transfer, or a Yield Mode
 * operation while [isYieldModeEnabled]. `null` for anything else and for an operation [displayGate] hides, so every
 * list drops the same operations.
 */
class JointOperationSubjectResolver(
    private val transferResolver: JointOperationTransferResolver,
    private val yieldResolver: JointOperationYieldResolver,
    private val displayGate: JointOperationDisplayGate,
    private val isYieldModeEnabled: () -> Boolean,
) {

    /** @param currencies the currencies the operation may be about; one token narrows the answer to that token */
    suspend fun resolve(
        account: Account.Joint,
        jointAccount: JointAccount,
        operation: JointOperation,
        network: Network,
        currencies: List<CryptoCurrency>,
    ): JointOperationSubject? {
        val safeAddress = jointAccount.safeAddress ?: return null

        val transfer = transferResolver.resolve(
            safeTx = operation.safeTx,
            currencies = currencies,
            network = network,
            safeAddress = safeAddress,
        )
        if (transfer != null) {
            // The withdraw of the fee is a Yield Mode call, so it is read under the same toggle
            if (transfer.feeWithdraw != null && !isYieldModeEnabled()) return null

            val isShown = displayGate.isShown(
                account = account,
                jointAccount = jointAccount,
                operation = operation,
                network = network,
                transfer = transfer,
            )
            return transfer.takeIf { isShown }
        }
        if (!isYieldModeEnabled()) return null

        val yield = yieldResolver.resolve(
            safeTx = operation.safeTx,
            currencies = currencies,
            network = network,
            safeAddress = safeAddress,
        ) ?: return null
        // No screen shows a pending approval yet, and a withdraw only closes another operation
        if (yield.intent is JointYieldIntent.Approve || yield.intent is JointYieldIntent.Withdraw) return null

        val isShown = displayGate.isYieldShown(
            account = account,
            jointAccount = jointAccount,
            operation = operation,
            network = network,
            yield = yield,
        )
        return yield.takeIf { isShown }
    }
}