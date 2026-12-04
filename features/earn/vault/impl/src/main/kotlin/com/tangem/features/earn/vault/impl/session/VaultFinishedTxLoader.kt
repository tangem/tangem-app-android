package com.tangem.features.earn.vault.impl.session

import com.tangem.domain.earn.vault.EarnVaultRepository
import com.tangem.domain.earn.vault.models.EarnVaultTransaction
import com.tangem.domain.earn.vault.models.EarnVaultTransactionStatus
import com.tangem.domain.earn.vault.models.EarnVaultTransactionType
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.features.earn.api.EarnFeatureToggles
import com.tangem.features.earn.product.api.session.EarnFinishedTx
import com.tangem.features.earn.product.api.session.EarnFinishedTxLoader
import com.tangem.features.earn.vault.impl.product.vaultOfferId
import com.tangem.features.earn.vault.impl.supplier.VaultMarketMatcher
import com.tangem.utils.logging.TangemLogger
import kotlinx.coroutines.flow.first
import javax.inject.Inject

internal class VaultFinishedTxLoader @Inject constructor(
    private val repository: EarnVaultRepository,
    private val marketMatcher: VaultMarketMatcher,
    private val toggles: EarnFeatureToggles,
) : EarnFinishedTxLoader {

    override suspend fun load(params: EarnFinishedTxLoader.Params): EarnFinishedTx? {
        if (!toggles.isGauntletVaultEnabled) return null

        val id = params.transactionId
        val transaction = repository.getTransaction(id)
            .onLeft { TangemLogger.e("Vault: the pushed transaction $id is not loaded: $it") }
            .getOrNull()
            ?: return null

        if (!transaction.isCompletedWithdrawal() || !isVaultOf(transaction, params.currency)) {
            TangemLogger.e(
                "Vault: the pushed transaction $id is not a completed withdrawal of ${params.currency.symbol}",
            )
            return null
        }

        val status = transaction.toTxStatus(params.currency, VaultTxContext())
        val result = status.result ?: return null
        return EarnFinishedTx(
            productId = vaultOfferId(transaction.vaultId),
            status = status,
            result = result,
            explorerHash = transaction.settlementTxHash ?: transaction.txHash,
            amount = transaction.receivedAmount ?: transaction.amount,
            timestamp = transaction.completedAt,
        )
    }

    private fun EarnVaultTransaction.isCompletedWithdrawal(): Boolean =
        type == EarnVaultTransactionType.WITHDRAW && status == EarnVaultTransactionStatus.COMPLETED

    /** The transaction was converted against its market, so the markets are loaded by now */
    private suspend fun isVaultOf(transaction: EarnVaultTransaction, currency: CryptoCurrency): Boolean {
        val markets = repository.marketsFlow().first().orEmpty().filter { it.id.vaultId == transaction.vaultId }
        return marketMatcher.match(currencies = listOf(currency), markets = markets).isNotEmpty()
    }
}