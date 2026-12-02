package com.tangem.data.txhistory.list

import com.tangem.data.txhistory.repository.converter.EarnVaultOperationConverter
import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import com.tangem.domain.txhistory.TxHistoryFeatureToggles
import com.tangem.domain.txhistory.model.EarnVaultOperation
import com.tangem.domain.txhistory.model.EarnVaultTx
import com.tangem.domain.walletmanager.WalletManagersFacade
import com.tangem.store.datasource.txhistory.db.dao.EarnVaultTransactionDao
import com.tangem.store.datasource.txhistory.db.entity.earnvault.EarnVaultTransactionEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import javax.inject.Inject

/**
 * Earn vault operations of the viewed currency's address, split by how they appear in this currency's history.
 *
 * @property claimOnly operations of another currency of the same network: their on-chain transactions are still
 *  absorbed here, so a vault step never surfaces as a bare transfer without its pair
 * @property lateSettlements rows submitted before the loaded window, read only for their settlement: shown only once
 *  one of their transactions is loaded, so a long-settled operation does not trail the page dated at its submission
 */
internal data class EarnVaultOverlay(
    val shown: List<EarnVaultTx>,
    val claimOnly: List<EarnVaultOperation>,
    val lateSettlements: List<EarnVaultTx> = emptyList(),
) {
    companion object {
        val EMPTY = EarnVaultOverlay(shown = emptyList(), claimOnly = emptyList())
    }
}

internal class EarnVaultTransfers @Inject constructor(
    private val dao: EarnVaultTransactionDao,
    private val walletManagersFacade: WalletManagersFacade,
    private val featureToggles: TxHistoryFeatureToggles,
) {

    private val operationConverter = EarnVaultOperationConverter()

    @OptIn(ExperimentalCoroutinesApi::class)
    fun observe(
        userWalletId: UserWalletId,
        currency: CryptoCurrency,
        fromBlockTimeMillis: Long,
    ): Flow<EarnVaultOverlay> {
        if (!featureToggles.isEarnVaultHistoryEnabled) return flowOf(EarnVaultOverlay.EMPTY)

        return flow { emit(walletManagersFacade.getDefaultAddress(userWalletId, currency.network)?.lowercase()) }
            .flatMapLatest { address ->
                if (address == null) return@flatMapLatest flowOf(EarnVaultOverlay.EMPTY)

                val fromSubmittedAtMillis = (fromBlockTimeMillis - VAULT_LOWER_BOUND_SKEW_MILLIS).coerceAtLeast(0)
                dao.observe(
                    userWalletId = userWalletId.stringValue,
                    networkId = currency.network.rawId,
                    address = address,
                    fromSubmittedAtMillis = fromSubmittedAtMillis,
                ).map { entities -> entities.toOverlay(currency, fromSubmittedAtMillis) }
            }
    }

    private fun List<EarnVaultTransactionEntity>.toOverlay(
        currency: CryptoCurrency,
        fromSubmittedAtMillis: Long,
    ): EarnVaultOverlay {
        val shown = mutableListOf<EarnVaultTx>()
        val claimOnly = mutableListOf<EarnVaultOperation>()
        val lateSettlements = mutableListOf<EarnVaultTx>()
        forEach { entity ->
            val operation = operationConverter.convert(entity) ?: return@forEach
            val isIncoming = entity.sideIn(currency, operation)
            when {
                isIncoming == null -> claimOnly += operation
                entity.submittedAtMillis < fromSubmittedAtMillis -> lateSettlements += EarnVaultTx(
                    operation = operation,
                    isIncoming = isIncoming,
                    legs = emptyList(),
                )
                else -> shown += EarnVaultTx(operation = operation, isIncoming = isIncoming, legs = emptyList())
            }
        }
        return EarnVaultOverlay(shown = shown, claimOnly = claimOnly, lateSettlements = lateSettlements)
    }

    /** Whether [currency] receives (`true`) or spends (`false`) in this operation, or `null` when it is not shown there */
    private fun EarnVaultTransactionEntity.sideIn(currency: CryptoCurrency, operation: EarnVaultOperation): Boolean? {
        if (!isShownIn(currency, operation)) return null

        return when (operation.type) {
            EarnVaultOperation.Type.DEPOSIT -> false
            EarnVaultOperation.Type.WITHDRAW -> true
            EarnVaultOperation.Type.UNWRAP -> currency is CryptoCurrency.Coin
        }
    }

    /**
     * A completed queued withdrawal of a wrapNative market pays out in the wrapped token, so it moves there from the
     * market currency; the native coin only gets the funds through the separate unwrap.
     */
    private fun EarnVaultTransactionEntity.isShownIn(currency: CryptoCurrency, operation: EarnVaultOperation): Boolean {
        val isMarketCurrency = when (currency) {
            is CryptoCurrency.Coin -> tokenContractAddress == null
            is CryptoCurrency.Token -> tokenContractAddress.equals(currency.contractAddress, ignoreCase = true)
        }
        val isWrappedCurrency = currency is CryptoCurrency.Token &&
            wrappedTokenAddress.equals(currency.contractAddress, ignoreCase = true)

        return when (operation.type) {
            EarnVaultOperation.Type.DEPOSIT -> isMarketCurrency
            EarnVaultOperation.Type.WITHDRAW -> {
                val isPaidInWrapped = operation.isQueued &&
                    operation.status == EarnVaultOperation.Status.COMPLETED &&
                    wrappedTokenAddress != null
                if (isPaidInWrapped) isWrappedCurrency else isMarketCurrency
            }
            EarnVaultOperation.Type.UNWRAP -> currency is CryptoCurrency.Coin || isWrappedCurrency
        }
    }

    private companion object {
        /**
         * The bound arrives as a block time, while the filter is on the operation's submit time, which comes before
         * its first block.
         */
        const val VAULT_LOWER_BOUND_SKEW_MILLIS = 3_600_000L
    }
}