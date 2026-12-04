package com.tangem.data.txhistory.list

import com.tangem.domain.account.supplier.SingleAccountListSupplier
import com.tangem.domain.jointaccount.network.JointNetworkReader
import com.tangem.domain.jointaccount.model.FinishedJointOperation
import com.tangem.domain.jointaccount.model.JointYieldIntent
import com.tangem.domain.jointaccount.safe.JointOperationTransferResolver
import com.tangem.domain.jointaccount.safe.JointOperationYieldResolver
import com.tangem.domain.models.account.Account
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.currency.isJoint
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.model.JointOperationTx
import com.tangem.domain.txhistory.repository.JointOperationHistoryRepository
import com.tangem.features.jointaccount.JointAccountFeatureToggles
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * Finished joint operations over [CryptoCurrency] in its joint account, as history rows not yet matched to the chain:
 * the transfers that moved it and, for a token, its Yield Mode operations. An operation over another token of the
 * same network, or one that is neither, stays out.
 */
internal class FinishedJointOperations @Inject constructor(
    private val accountListSupplier: SingleAccountListSupplier,
    private val networkReader: JointNetworkReader,
    private val transferResolver: JointOperationTransferResolver,
    private val yieldResolver: JointOperationYieldResolver,
    private val repository: JointOperationHistoryRepository,
    private val featureToggles: JointAccountFeatureToggles,
) {

    /**
     * @param fromFinishedAtMillis no skew is applied: the backend marks an operation finished only after its receipt,
     * so it never finishes earlier than its block
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(
        userWalletId: UserWalletId,
        currency: CryptoCurrency,
        fromFinishedAtMillis: Long,
    ): Flow<List<JointOperationTx>> {
        if (!currency.isJoint) return flowOf(emptyList())

        return accountListSupplier(userWalletId)
            .map { accountList ->
                accountList.accounts
                    .filterIsInstance<Account.Joint>()
                    .firstOrNull { account -> account.cryptoCurrencies.any { it.network == currency.network } }
                    ?.accountId
            }
            .distinctUntilChanged()
            .flatMapLatest { accountId ->
                val chainId = networkReader.getChainId(currency.network).getOrNull()
                if (accountId == null || chainId == null) return@flatMapLatest flowOf(emptyList())

                repository.getFinishedOperations(
                    accountId = accountId,
                    chainId = chainId,
                    fromFinishedAtMillis = fromFinishedAtMillis,
                ).map { operations ->
                    operations.mapNotNull { operation -> operation.toRow(currency) }
                }
            }
    }

    private fun FinishedJointOperation.toRow(currency: CryptoCurrency): JointOperationTx? {
        val transfer = transferResolver.resolve(
            safeTx = safeTx,
            currencies = listOf(currency),
            network = currency.network,
            safeAddress = safeAddress,
        )
        if (transfer != null) return JointOperationTx.Transfer(operation = this, transfer = transfer, txInfo = null)
        if (!featureToggles.isJointAccountYieldModeEnabled) return null

        return yieldResolver
            .resolve(
                safeTx = safeTx,
                currencies = listOf(currency),
                network = currency.network,
                safeAddress = safeAddress,
            )
            // A withdraw only closes another operation and is not a row of its own
            ?.takeUnless { yield -> yield.intent is JointYieldIntent.Withdraw }
            ?.let { yield -> JointOperationTx.Yield(operation = this, yield = yield, txInfo = null) }
    }
}