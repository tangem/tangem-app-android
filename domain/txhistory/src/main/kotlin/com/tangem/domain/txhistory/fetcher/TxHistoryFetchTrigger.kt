package com.tangem.domain.txhistory.fetcher

import com.tangem.domain.models.currency.CryptoCurrency
import com.tangem.domain.models.wallet.UserWalletId
import kotlinx.coroutines.CoroutineScope

sealed interface TxHistoryFetchTrigger {

    val walletId: UserWalletId

    data class TokenDetailsOpen(
        override val walletId: UserWalletId,
        val currency: CryptoCurrency,
        val modelScope: CoroutineScope,
    ) : TxHistoryFetchTrigger,
        TxHistoryExpressTrigger,
        TxHistoryJointOperationTrigger,
        TxHistoryEarnVaultTrigger

    data class TokenDetailsPTR(
        override val walletId: UserWalletId,
        val currency: CryptoCurrency,
        val modelScope: CoroutineScope,
    ) : TxHistoryFetchTrigger,
        TxHistoryExpressTrigger,
        TxHistoryJointOperationTrigger,
        TxHistoryEarnVaultTrigger

    data class WalletSelected(
        override val walletId: UserWalletId,
    ) : TxHistoryFetchTrigger, TxHistoryExpressTrigger, TxHistoryJointOperationTrigger

    data class OnExpressOperationExecute(
        override val walletId: UserWalletId,
        val type: Operation,
        val txId: String,
    ) : TxHistoryFetchTrigger, TxHistoryExpressTrigger {
        sealed interface Operation
        data object Swap : Operation
        data object Onramp : Operation
    }

    /** A push about an Earn vault withdrawal: its operation is re-read by id, so an open history shows the change */
    data class EarnVaultTransactionPush(
        override val walletId: UserWalletId,
        val currency: CryptoCurrency,
        val transactionId: String,
    ) : TxHistoryFetchTrigger, TxHistoryEarnVaultTrigger

    /** A periodic refresh while a joint account's history is on screen */
    data class JointHistoryPoll(
        override val walletId: UserWalletId,
    ) : TxHistoryFetchTrigger, TxHistoryJointOperationTrigger
}

sealed interface TxHistoryExpressTrigger : TxHistoryFetchTrigger
sealed interface TxHistoryJointOperationTrigger : TxHistoryFetchTrigger
sealed interface TxHistoryEarnVaultTrigger : TxHistoryFetchTrigger