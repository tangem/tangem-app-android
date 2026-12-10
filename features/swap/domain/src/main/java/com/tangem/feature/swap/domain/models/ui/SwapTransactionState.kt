package com.tangem.feature.swap.domain.models.ui

import com.tangem.domain.tangempay.TangemPayWithdrawExchangeState
import com.tangem.domain.swap.models.SwapCurrencyStatus
import com.tangem.domain.transaction.error.SendTransactionError
import com.tangem.feature.swap.domain.models.ExpressDataError
import com.tangem.feature.swap.domain.models.SwapAmount
import com.tangem.feature.swap.domain.models.domain.ExpressTransactionModel
import com.tangem.feature.swap.domain.models.domain.SwapDataModel
import com.tangem.feature.swap.domain.models.domain.SwapProvider
import java.math.BigDecimal

sealed class SwapTransactionState {

    data class TxSent(
        val fromAmount: String? = null,
        val fromAmountValue: BigDecimal? = null,
        val toAmount: String? = null,
        val toAmountValue: BigDecimal? = null,
        val txHash: String,
        val txId: String,
        val txExternalUrl: String? = null,
        val timestamp: Long,
    ) : SwapTransactionState()

    data class TangemPayWithdrawalData(
        val cryptoAmount: BigDecimal,
        val cexAddress: String,
        val fromAmount: String?,
        val fromAmountValue: BigDecimal?,
        val toAmount: String?,
        val toAmountValue: BigDecimal?,
        val storeData: StoreTransactionData,
        val exchangeData: TangemPayWithdrawExchangeState,
    ) : SwapTransactionState() {

        data class StoreTransactionData(
            val fromSwapCurrencyStatus: SwapCurrencyStatus,
            val toSwapCurrencyStatus: SwapCurrencyStatus,
            val amount: SwapAmount,
            val swapProvider: SwapProvider,
            val swapDataModel: SwapDataModel,
            val txExternalUrl: String?,
            val txExternalId: String?,
            val averageDuration: Int?,
        )
    }

    /** A swap out of the collectibles vault: the vault sends [amount] to the CEX deposit address of [swapData]. */
    data class CollectiblesWithdrawalData(
        val amount: SwapAmount,
        val swapData: SwapDataModel,
        val fromAmount: String,
        val toAmount: String,
    ) : SwapTransactionState() {

        val cexTransaction: ExpressTransactionModel.CEX
            get() = swapData.transaction as ExpressTransactionModel.CEX
    }

    data object DemoMode : SwapTransactionState()

    sealed class Error : SwapTransactionState() {
        data class TransactionError(val error: SendTransactionError?) : Error()

        data class ExpressError(val error: ExpressDataError) : Error()

        data object UnknownError : Error()

        data class TangemPayWithdrawalError(val txId: String) : Error()

        data class SolanaGaslessError(
            val error: com.tangem.domain.transaction.error.SolanaGaslessError,
        ) : Error()
    }
}